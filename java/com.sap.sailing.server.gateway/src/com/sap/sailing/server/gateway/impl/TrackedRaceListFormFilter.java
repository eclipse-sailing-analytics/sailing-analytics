package com.sap.sailing.server.gateway.impl;

import java.io.IOException;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;

/**
 * Preserves the tracked-race list's form before Shiro reads servlet parameters, so Jersey can bind the original
 * form without its consumed-body warning or query/form fallback. This endpoint needs the complete form to select
 * races, so buffering it with Jetty's configured form limits does not change a streaming protocol.
 * <p>
 * Mapped in {@code WEB-INF/web.xml} only to {@code /api/v1/trackedRaces/getRaces} (including its trailing-slash alias),
 * before Shiro. Never map this filter to all requests: other servlets may read large or open-ended POST bodies.
 * Only URL-encoded POST forms are wrapped; other methods and media types pass through unchanged.
 */
public class TrackedRaceListFormFilter implements Filter {
    @Override
    public void doFilter(final ServletRequest request, final ServletResponse response, final FilterChain chain)
            throws IOException, ServletException {
        chain.doFilter(TrackedRaceListFormRequest.wrap(request), response);
    }

    @Override
    public void init(final FilterConfig filterConfig) {
    }

    @Override
    public void destroy() {
    }
}
