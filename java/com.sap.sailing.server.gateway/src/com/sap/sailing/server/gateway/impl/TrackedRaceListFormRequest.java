package com.sap.sailing.server.gateway.impl;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import javax.servlet.ServletRequest;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;

import org.apache.commons.io.input.TeeInputStream;
import org.eclipse.jetty.http.BadMessageException;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.http.MimeTypes;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.util.MultiMap;
import org.eclipse.jetty.util.UrlEncoded;

/**
 * Used only by {@link TrackedRaceListFormFilter} for the finite tracked-race list form, which must be read in full
 * to select races. Keeps that form available to Jersey after Shiro has looked for session IDs or credentials. Jetty normally
 * consumes the request body when a filter calls {@link HttpServletRequest#getParameter(String)}. Jersey can recover
 * servlet parameters in that case, but logs a warning and cannot distinguish form values from query values.
 * <p>
 * Before Shiro runs, this wrapper decodes the form with Jetty's own decoder and configured size/key limits, copying
 * the bytes as they are read. {@link Request#setContentParameters(MultiMap)} gives the decoded form back to Jetty so
 * its normal parameter APIs, including query-before-form precedence, remain available to authentication filters.
 * Downstream body readers receive the original bytes, not a reconstructed form, so Jersey binds only form values
 * to {@code @FormParam}. Cookies, session handling and form authentication therefore retain their parameter access.
 * <p>
 * This adapter deliberately uses the Jetty servlet container deployed by this application. It wraps only untouched
 * form POSTs at the filter's explicitly mapped endpoint. Do not install it in a shared security filter: reading
 * until the end of a request would prevent streaming servlets from responding while a client is still writing.
 * It must run before any filter reads
 * form parameters and supports the synchronous servlet I/O used by Shiro and Jersey.
 */
class TrackedRaceListFormRequest extends HttpServletRequestWrapper {
    private final ServletInputStream body;
    private boolean streamRequested;
    private BufferedReader reader;

    static ServletRequest wrap(final ServletRequest request) throws IOException {
        ServletRequest result = request;
        if (request instanceof HttpServletRequest) {
            final HttpServletRequest httpRequest = (HttpServletRequest) request;
            final Request jettyRequest = Request.getBaseRequest(request);
            if (jettyRequest != null && jettyRequest.getInputState() == 0
                    && "POST".equalsIgnoreCase(httpRequest.getMethod())
                    && MimeTypes.Type.FORM_ENCODED.is(HttpFields.valueParameters(httpRequest.getContentType(),
                            /* parameters */ null))) {
                result = new TrackedRaceListFormRequest(httpRequest, jettyRequest);
            }
        }
        return result;
    }

    private TrackedRaceListFormRequest(final HttpServletRequest request, final Request jettyRequest) throws IOException {
        super(request);
        final int maxLength = jettyRequest.getContext().getContextHandler().getMaxFormContentSize();
        final int maxKeys = jettyRequest.getContext().getContextHandler().getMaxFormKeys();
        if (maxLength >= 0 && request.getContentLengthLong() > maxLength) {
            throw new BadMessageException(/* code */ 400, "Form is larger than max length " + maxLength);
        }
        final String contentEncoding = request.getHeader("Content-Encoding");
        if (contentEncoding != null && !"identity".equalsIgnoreCase(contentEncoding)) {
            throw new BadMessageException(/* code */ 415, "Unsupported Content-Encoding");
        }
        final ByteArrayOutputStream copy = new ByteArrayOutputStream();
        final MultiMap<String> formParameters = new MultiMap<>();
        try {
            UrlEncoded.decodeTo(new TeeInputStream(request.getInputStream(), copy), formParameters,
                    request.getCharacterEncoding(), maxLength, maxKeys);
        } catch (final IllegalArgumentException | IllegalStateException e) {
            throw new BadMessageException(/* code */ 400, "Unable to parse form content", e);
        }
        jettyRequest.setContentParameters(formParameters);
        final ByteArrayInputStream bytes = new ByteArrayInputStream(copy.toByteArray());
        body = new ServletInputStream() {
            @Override
            public int read() {
                return bytes.read();
            }

            @Override
            public int read(final byte[] target, final int offset, final int length) {
                return bytes.read(target, offset, length);
            }

            @Override
            public boolean isFinished() {
                return bytes.available() == 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(final ReadListener listener) {
                throw new IllegalStateException("Buffered form requests use synchronous servlet I/O");
            }
        };
    }

    @Override
    public ServletInputStream getInputStream() {
        if (reader != null) {
            throw new IllegalStateException("getReader() has already been called");
        }
        streamRequested = true;
        return body;
    }

    @Override
    public BufferedReader getReader() throws IOException {
        if (streamRequested) {
            throw new IllegalStateException("getInputStream() has already been called");
        }
        if (reader == null) {
            reader = new BufferedReader(new InputStreamReader(body, getCharacterEncoding() == null
                    ? StandardCharsets.ISO_8859_1.name() : getCharacterEncoding()));
        }
        return reader;
    }
}
