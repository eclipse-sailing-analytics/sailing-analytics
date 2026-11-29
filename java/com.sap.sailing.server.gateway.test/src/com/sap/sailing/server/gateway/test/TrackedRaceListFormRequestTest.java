package com.sap.sailing.server.gateway.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.Serializable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import javax.servlet.DispatcherType;
import javax.servlet.Servlet;
import javax.servlet.ServletConfig;
import javax.servlet.ServletInputStream;
import javax.servlet.ServletOutputStream;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.MediaType;

import org.apache.shiro.SecurityUtils;
import org.apache.shiro.realm.SimpleAccountRealm;
import org.apache.shiro.session.Session;
import org.apache.shiro.session.mgt.SimpleSession;
import org.apache.shiro.session.mgt.eis.MemorySessionDAO;
import org.apache.shiro.subject.SimplePrincipalCollection;
import org.apache.shiro.subject.support.DefaultSubjectContext;
import org.apache.shiro.web.filter.mgt.DefaultFilterChainManager;
import org.apache.shiro.web.filter.mgt.PathMatchingFilterChainResolver;
import org.apache.shiro.web.mgt.DefaultWebSecurityManager;
import org.apache.shiro.web.servlet.ShiroHttpSession;
import org.apache.shiro.web.servlet.SimpleCookie;
import org.eclipse.jetty.server.LocalConnector;
import org.eclipse.jetty.server.LocalConnector.LocalEndPoint;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.servlet.FilterHolder;
import org.eclipse.jetty.servlet.ServletContextHandler;
import org.eclipse.jetty.servlet.ServletHolder;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sap.sailing.server.gateway.impl.TrackedRaceListFormFilter;
import com.sap.sailing.server.gateway.jaxrs.api.TrackedRaceListResource;
import com.sap.sailing.server.interfaces.RacingEventService;
import com.sap.sse.security.BearerTokenOrBasicOrFormOrAnonymousAuthenticationFilter;
import com.sap.sse.security.NoSessionStorageSessionDAO;
import com.sap.sse.security.SecurityWebSessionManager;
import com.sap.sse.security.shiro.ShiroFilterForAllButOptionsRequests;
import com.sun.jersey.api.core.DefaultResourceConfig;
import com.sun.jersey.spi.container.servlet.ServletContainer;
import com.sun.jersey.spi.container.servlet.WebComponent;

/**
 * Exercises the tracked-race list through Jetty, Shiro and Jersey, rather than calling its resource methods directly.
 * Remote servers POST a form without a session cookie; Shiro's session-ID lookup must leave that form available to
 * Jersey. Otherwise Jersey logs a consumed-form warning even though its fallback still supplies the
 * {@code @FormParam} values and the race list succeeds. Both the response and the absence of that warning are part of
 * the regression contract. Jetty's {@link LocalConnector} processes real HTTP messages without opening a network port.
 */
public class TrackedRaceListFormRequestTest {
    private static final String ENDPOINT = "/sailingserver/api/v1/trackedRaces/getRaces";
    private static final UUID INCLUDED_EVENT = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID OTHER_EVENT = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private final RacingEventService service = mock(RacingEventService.class);
    private final Server server = new Server();
    private final LocalConnector connector = new LocalConnector(server);
    private final ServletContextHandler context = new ServletContextHandler();
    private final MemorySessionDAO sessionDAO = new MemorySessionDAO();
    private final SimpleAccountRealm realm = new SimpleAccountRealm();
    private final DefaultWebSecurityManager securityManager = new DefaultWebSecurityManager(realm);
    private final Logger jerseyLogger = Logger.getLogger(WebComponent.class.getName());
    private final List<LogRecord> warnings = new CopyOnWriteArrayList<>();
    private final Handler warningHandler = new Handler() {
        @Override
        public void publish(final LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()
                    && "filterFormParameters".equals(record.getSourceMethodName())) {
                warnings.add(record);
            }
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private Level previousLogLevel;

    @BeforeEach
    public void startServer() throws Exception {
        when(service.getLocalRaceList(any())).thenAnswer(invocation -> new HashMap<>());
        when(service.getRemoteRaceList(any())).thenAnswer(invocation -> new HashMap<>());
        // Run the real session lookup without starting the constructor's OSGi service-waiting thread.
        final SecurityWebSessionManager sessions = mock(SecurityWebSessionManager.class, CALLS_REAL_METHODS);
        sessions.setSessionIdCookie(new SimpleCookie(ShiroHttpSession.DEFAULT_SESSION_ID_NAME));
        sessions.setSessionIdCookieEnabled(true);
        sessions.setSessionDAO(sessionDAO);
        sessions.setSessionValidationSchedulerEnabled(false);
        realm.addAccount("sailor", "secret");
        securityManager.setSessionManager(sessions);
        securityManager.setSubjectDAO(new NoSessionStorageSessionDAO());
        final DefaultFilterChainManager chains = new DefaultFilterChainManager();
        chains.addFilter("authentication", new BearerTokenOrBasicOrFormOrAnonymousAuthenticationFilter());
        chains.createChain("/**", "authentication");
        final PathMatchingFilterChainResolver resolver = new PathMatchingFilterChainResolver();
        resolver.setFilterChainManager(chains);
        final ShiroFilterForAllButOptionsRequests shiro = new ShiroFilterForAllButOptionsRequests() {
            @Override
            public void init() {
                // The test supplies the same filter and security components directly, without an OSGi web environment.
            }
        };
        shiro.setSecurityManager(securityManager);
        shiro.setFilterChainResolver(resolver);
        context.setContextPath("/sailingserver");
        context.addFilter(new FilterHolder(new TrackedRaceListFormFilter()), "/api/v1/trackedRaces/getRaces",
                EnumSet.of(DispatcherType.REQUEST));
        context.addFilter(new FilterHolder(new TrackedRaceListFormFilter()), "/api/v1/trackedRaces/getRaces/",
                EnumSet.of(DispatcherType.REQUEST));
        // Test-only diagnostic resource for observing authentication, servlet parameters and exact body bytes.
        context.addFilter(new FilterHolder(new TrackedRaceListFormFilter()), "/api/body", EnumSet.of(DispatcherType.REQUEST));
        context.addFilter(new FilterHolder(shiro), "/*", EnumSet.of(DispatcherType.REQUEST));
        context.addServlet(new ServletHolder(new StreamingServlet()), "/stream");
        final DefaultResourceConfig resources = new DefaultResourceConfig();
        resources.getSingletons().add(new TestTrackedRaceListResource(service));
        resources.getSingletons().add(new BodyResource());
        context.addServlet(new ServletHolder(new ServletContainer(resources)), "/api/*");
        server.addConnector(connector);
        server.setHandler(context);
        previousLogLevel = jerseyLogger.getLevel();
        jerseyLogger.setLevel(Level.ALL);
        jerseyLogger.addHandler(warningHandler);
        server.start();
    }

    @AfterEach
    public void stopServer() throws Exception {
        try {
            server.stop();
        } finally {
            securityManager.destroy();
            jerseyLogger.removeHandler(warningHandler);
            jerseyLogger.setLevel(previousLogLevel);
        }
    }

    @Test
    public void formPostWithoutSessionCookieDoesNotWarn() throws Exception {
        final String form = "transitive=true&events=" + INCLUDED_EVENT + "&pred=incl";
        final String response = post(ENDPOINT + "?transitive=true", form);
        assertSuccessfulRaceListResponse(response);
        verify(service).getLocalRaceList(argThat(filter -> filter.test(INCLUDED_EVENT) && !filter.test(OTHER_EVENT)));
        verify(service).getRemoteRaceList(argThat(filter -> filter.test(INCLUDED_EVENT) && !filter.test(OTHER_EVENT)));
        assertTrue(warnings.isEmpty(), () -> "Jersey consumed-form warnings: "
                + warnings.stream().map(LogRecord::getMessage).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    public void postUsesFormParametersRatherThanConflictingQueryParameters() throws Exception {
        final String response = post(ENDPOINT + "?transitive=true&pred=incl&events=" + OTHER_EVENT,
                "transitive=false&events=" + INCLUDED_EVENT + "&pred=excl");
        assertSuccessfulRaceListResponse(response);
        verify(service).getLocalRaceList(argThat(filter -> !filter.test(INCLUDED_EVENT) && filter.test(OTHER_EVENT)));
        verify(service, never()).getRemoteRaceList(any());
        assertTrue(warnings.isEmpty(), "The form must reach Jersey intact, without its consumed-form fallback");
    }

    @Test
    public void getStillUsesQueryParameters() throws Exception {
        final String response = connector.getResponse("GET " + ENDPOINT
                + "?transitive=true&events=" + INCLUDED_EVENT + "&pred=incl HTTP/1.0\r\n"
                + "Host: localhost\r\nConnection: close\r\n\r\n");
        assertSuccessfulRaceListResponse(response);
        verify(service).getRemoteRaceList(argThat(filter -> filter.test(INCLUDED_EVENT) && !filter.test(OTHER_EVENT)));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void postDefaultsRemainLocalAndExcludeNoEvents() throws Exception {
        final String response = post(ENDPOINT, "unrelated=value");
        assertSuccessfulRaceListResponse(response);
        verify(service).getLocalRaceList(argThat(filter -> filter.test(INCLUDED_EVENT) && filter.test(OTHER_EVENT)));
        verify(service, never()).getRemoteRaceList(any());
        assertTrue(warnings.isEmpty());
    }

    private String post(final String uri, final String form) throws Exception {
        return post(uri, form, MediaType.APPLICATION_FORM_URLENCODED, "");
    }

    @Test
    public void formLoginPreservesRawBodyAndServletParameterSemantics() throws Exception {
        final String form = "username=sailor&password=secret&repeated=one&repeated=two&name=Gr%C3%BC%C3%9Fe+%2B&empty=";
        final JSONObject response = parseBody(post("/sailingserver/api/body?repeated=query", form));
        assertEquals(form, response.get("body"));
        assertEquals("sailor", response.get("principal"));
        assertEquals(Boolean.TRUE, response.get("authenticated"));
        final JSONObject parameters = (JSONObject) response.get("parameters");
        assertEquals(Arrays.asList("query", "one", "two"), parameters.get("repeated"));
        assertEquals(Arrays.asList("Grüße +"), parameters.get("name"));
        assertEquals(Arrays.asList(""), parameters.get("empty"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void basicAuthenticationStillTakesPrecedenceOverFormCredentials() throws Exception {
        final String form = "username=wrong&password=wrong&value=%2b+%20";
        final String authorization = Base64.getEncoder().encodeToString("sailor:secret".getBytes("UTF-8"));
        final JSONObject response = parseBody(post("/sailingserver/api/body", form,
                MediaType.APPLICATION_FORM_URLENCODED, "Authorization: Basic " + authorization + "\r\n"));
        assertEquals(form, response.get("body"));
        assertEquals("sailor", response.get("principal"));
        assertEquals(Boolean.TRUE, response.get("authenticated"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void sessionIdInFormRemainsAvailableToShiro() throws Exception {
        final Serializable sessionId = sessionDAO.create(new SimpleSession());
        final String form = "JSESSIONID=" + sessionId + "&value=one";
        final JSONObject response = parseBody(post("/sailingserver/api/body", form));
        assertEquals(sessionId.toString(), response.get("sessionId"));
        assertEquals(form, response.get("body"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void sessionCookieRemainsAvailableToShiro() throws Exception {
        final Serializable sessionId = sessionDAO.create(new SimpleSession());
        final String form = "value=one";
        final JSONObject response = parseBody(post("/sailingserver/api/body", form, MediaType.APPLICATION_FORM_URLENCODED,
                "Cookie: JSESSIONID=" + sessionId + "\r\n"));
        assertEquals(sessionId.toString(), response.get("sessionId"));
        assertEquals(form, response.get("body"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void sessionIdInQueryRemainsAvailableToShiro() throws Exception {
        final Serializable sessionId = sessionDAO.create(new SimpleSession());
        final String form = "value=one";
        final JSONObject response = parseBody(post("/sailingserver/api/body?jsessionid=" + sessionId, form));
        assertEquals(sessionId.toString(), response.get("sessionId"));
        assertEquals(form, response.get("body"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void explicitFormCharsetIsRespected() throws Exception {
        final String form = "name=Gr%FC%DFe";
        final JSONObject response = parseBody(post("/sailingserver/api/body", form,
                "application/x-www-form-urlencoded; charset=ISO-8859-1", ""));
        assertEquals(form, response.get("body"));
        assertEquals(Arrays.asList("Grüße"), ((JSONObject) response.get("parameters")).get("name"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void jsonBodyRemainsUntouched() throws Exception {
        final String json = "{\"value\":\"one\"}";
        final JSONObject response = parseBody(post("/sailingserver/api/body", json, MediaType.APPLICATION_JSON, ""));
        assertEquals(json, response.get("body"));
        assertTrue(((JSONObject) response.get("parameters")).isEmpty());
        assertEquals(Boolean.FALSE, response.get("authenticated"));
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void configuredFormSizeLimitIsRetained() throws Exception {
        context.setMaxFormContentSize(/* maxSize */ 8);
        assertBadForm(post(ENDPOINT, "value=too-long"));
    }

    @Test
    public void configuredFormKeyLimitIsRetained() throws Exception {
        context.setMaxFormKeys(/* max */ 1);
        assertBadForm(post(ENDPOINT, "one=1&two=2"));
    }

    @Test
    public void chunkedFormStillHonorsSizeLimit() throws Exception {
        context.setMaxFormContentSize(/* maxSize */ 8);
        assertBadForm(connector.getResponse("POST " + ENDPOINT + " HTTP/1.1\r\nHost: localhost\r\n"
                + "Content-Type: application/x-www-form-urlencoded\r\nTransfer-Encoding: chunked\r\n"
                + "Connection: close\r\n\r\ne\r\nvalue=too-long\r\n0\r\n\r\n"));
    }

    @Test
    public void malformedFormIsRejectedBeforeResourceDispatch() throws Exception {
        assertBadForm(post(ENDPOINT, "value=%XY"));
    }

    @Test
    public void formAtConfiguredLimitIsAccepted() throws Exception {
        context.setMaxFormContentSize(/* maxSize */ 8);
        final JSONObject response = parseBody(post("/sailingserver/api/body", "value=ok"));
        assertEquals("value=ok", response.get("body"));
        assertTrue(warnings.isEmpty());
    }

    private void assertBadForm(final String response) {
        assertTrue(response.startsWith("HTTP/1.1 400 ") || response.startsWith("HTTP/1.0 400 "), response);
        verify(service, never()).getLocalRaceList(any());
        assertTrue(warnings.isEmpty());
    }

    @Test
    public void streamingFormOutsideRaceListCanRespondBeforeRequestCompletes() throws Exception {
        assertStreamingResponseBeforeEnd(MediaType.APPLICATION_FORM_URLENCODED);
    }

    @Test
    public void streamingNonFormPostsCanRespondBeforeRequestCompletes() throws Exception {
        for (final String contentType : Arrays.asList("text/x-gwt-rpc; charset=UTF-8", MediaType.APPLICATION_OCTET_STREAM,
                "multipart/form-data; boundary=upload", MediaType.APPLICATION_JSON)) {
            assertStreamingResponseBeforeEnd(contentType);
        }
    }

    @Test
    public void largePostsOutsideRaceListAreNotSubjectToFormBufferLimits() throws Exception {
        context.setMaxFormContentSize(/* maxSize */ 8);
        final char[] characters = new char[256 * 1024];
        Arrays.fill(characters, 'x');
        final String body = new String(characters);
        final String headers = "Cookie: JSESSIONID=" + createAuthenticatedSession() + "\r\n";
        for (final String contentType : Arrays.asList(MediaType.APPLICATION_FORM_URLENCODED,
                "text/x-gwt-rpc; charset=UTF-8", MediaType.APPLICATION_OCTET_STREAM, "multipart/form-data; boundary=upload")) {
            final String response = post("/sailingserver/stream", body, contentType, headers);
            assertTrue(response.startsWith("HTTP/1.1 200 ") || response.startsWith("HTTP/1.0 200 "), response);
            assertTrue(response.contains("bytes=" + body.length()), contentType + ": " + response);
        }
    }

    private Serializable createAuthenticatedSession() {
        // Avoid pre-existing Shiro form-login/session parameter reads, isolating the added buffering behavior.
        final SimpleSession session = new SimpleSession();
        session.setAttribute(DefaultSubjectContext.AUTHENTICATED_SESSION_KEY, Boolean.TRUE);
        session.setAttribute(DefaultSubjectContext.PRINCIPALS_SESSION_KEY,
                new SimplePrincipalCollection("sailor", realm.getName()));
        return sessionDAO.create(session);
    }

    private void assertStreamingResponseBeforeEnd(final String contentType) throws Exception {
        final LocalEndPoint connection = connector.executeRequest("POST /sailingserver/stream HTTP/1.1\r\n"
                + "Host: localhost\r\nContent-Type: " + contentType + "\r\n"
                + "Cookie: JSESSIONID=" + createAuthenticatedSession()
                + "\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n1\r\nx\r\n");
        try {
            final ByteBuffer output = connection.waitForOutput(/* time */ 5, TimeUnit.SECONDS);
            assertNotNull(output, "No response arrived before the client finished its request body");
            assertTrue(StandardCharsets.UTF_8.decode(output).toString().contains("first=x"),
                    "The servlet must respond while the client still has an unfinished request body");
            connection.addInput("1\r\ny\r\n0\r\n\r\n");
            final ByteBuffer remainder = connection.waitForOutput(/* time */ 5, TimeUnit.SECONDS);
            assertNotNull(remainder, "The response must continue after the client sends the remaining body");
            assertTrue(StandardCharsets.UTF_8.decode(remainder).toString().contains("bytes=2"));
        } finally {
            connection.close();
        }
    }

    /** Responds to the first byte before reading the remainder; never accesses servlet parameters. */
    private static class StreamingServlet implements Servlet {
        @Override
        public void service(final ServletRequest request, final ServletResponse response) throws IOException {
            final ServletInputStream input = request.getInputStream();
            final ServletOutputStream output = response.getOutputStream();
            final int first = input.read();
            output.print("first=" + (char) first + "\n");
            response.flushBuffer();
            long count = first < 0 ? 0 : 1;
            final byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) {
                count += read;
            }
            output.print("bytes=" + count + "\n");
        }

        @Override
        public void init(final ServletConfig config) {
        }

        @Override
        public ServletConfig getServletConfig() {
            return null;
        }

        @Override
        public String getServletInfo() {
            return "Streaming regression fixture";
        }

        @Override
        public void destroy() {
        }
    }

    private JSONObject parseBody(final String response) throws Exception {
        assertTrue(response.startsWith("HTTP/1.1 200 ") || response.startsWith("HTTP/1.0 200 "), response);
        // LocalConnector represents HTTP wire bytes as ISO-8859-1; Jersey's JSON body is UTF-8.
        final String body = new String(response.substring(response.indexOf("\r\n\r\n") + 4)
                .getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
        return (JSONObject) new JSONParser().parse(body);
    }

    private String post(final String uri, final String form, final String contentType, final String extraHeaders)
            throws Exception {
        // HTTP/1.0 keeps the response body unchunked so the assertions can inspect the JSON directly.
        return connector.getResponse("POST " + uri + " HTTP/1.0\r\n"
                + "Host: localhost\r\nContent-Type: " + contentType + "\r\n" + extraHeaders
                + "Content-Length: " + form.length() + "\r\nConnection: close\r\n\r\n" + form);
    }

    private void assertSuccessfulRaceListResponse(final String response) {
        assertTrue(response.startsWith("HTTP/1.1 200 ") || response.startsWith("HTTP/1.0 200 "), response);
        assertEquals("[]", response.substring(response.indexOf("\r\n\r\n") + 4));
    }

    /** Verifies both Shiro's identity and servlet parameters alongside Jersey's unmodified request body. */
    @Path("/body")
    public static class BodyResource {
        @Context
        private HttpServletRequest request;

        @POST
        @Produces(MediaType.APPLICATION_JSON)
        public String echo(final String body) {
            final JSONObject result = new JSONObject();
            result.put("body", body);
            result.put("principal", SecurityUtils.getSubject().getPrincipal());
            result.put("authenticated", SecurityUtils.getSubject().isAuthenticated());
            final Session session = SecurityUtils.getSubject().getSession(/* create */ false);
            result.put("sessionId", session == null ? null : session.getId().toString());
            final JSONObject parameters = new JSONObject();
            request.getParameterMap().forEach((name, values) -> parameters.put(name, Arrays.asList(values)));
            result.put("parameters", parameters);
            return result.toJSONString();
        }
    }

    /** Supplies only the race service; all HTTP parameter binding and response construction use the real resource. */
    @Path("/v1/trackedRaces")
    public static class TestTrackedRaceListResource extends TrackedRaceListResource {
        private final RacingEventService service;

        public TestTrackedRaceListResource(final RacingEventService service) {
            this.service = service;
        }

        @Override
        public RacingEventService getService() {
            return service;
        }
    }
}
