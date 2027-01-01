package com.beemdevelopment.aegis.vault.sync;

import android.net.Uri;
import okhttp3.mockwebserver.*;
import okhttp3.tls.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import java.io.IOException;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class WebDavSyncTargetTest {
    private MockWebServer server;
    private HandshakeCertificates trust;
    @Before public void setup() throws Exception {
        HeldCertificate cert = new HeldCertificate.Builder().addSubjectAlternativeName("localhost").build();
        trust = new HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate()).build();
        server = new MockWebServer();
        server.useHttps(new HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory(), false);
        server.start();
    }
    @After public void close() throws Exception { server.shutdown(); }
    private WebDavSyncTarget target() {
        return new WebDavSyncTarget(Uri.parse(server.url("/secret-path").toString()), "alice", "secret".toCharArray(), trust.sslSocketFactory());
    }
    private MockResponse file(String body, String tag) {
        MockResponse response = new MockResponse().setBody(body);
        return tag == null ? response : response.setHeader("ETag", tag);
    }
    @Test public void connectionProbeRequiresPreconditionFailure() throws Exception {
        server.enqueue(file("old", "\"v1\""));
        server.enqueue(new MockResponse().setResponseCode(412));
        assertNotNull(target().testConnection().tag);
        server.takeRequest();
        RecordedRequest put = server.takeRequest();
        assertEquals("PUT", put.getMethod());
        assertEquals("*", put.getHeader("If-None-Match"));
        assertEquals("old", put.getBody().readUtf8());
    }
    @Test public void connectionProbeRejectsIgnoringServer() {
        server.enqueue(file("old", "\"v1\""));
        server.enqueue(new MockResponse().setResponseCode(204));
        assertThrows(SyncUnsupportedServerException.class, () -> target().testConnection());
    }
    @Test public void connectionProbeMissingFileDoesNotWrite() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(404));
        assertNull(target().testConnection().tag);
        assertEquals(1, server.getRequestCount());
    }
    @Test public void watchdogAbortsStalledResponse() {
        server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));
        WebDavClient client = new WebDavClient(server.url("/").toString(), "alice",
                "secret".toCharArray(), trust.sslSocketFactory(), 1000);
        long start = System.nanoTime();
        assertThrows(IOException.class, () -> client.request("GET", null, null, null));
        assertTrue(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) < 10000);
    }
    @Test public void strongTagConditionalPutAndVerification() throws Exception {
        server.enqueue(file("old", "\"v1\"")); server.enqueue(new MockResponse().setResponseCode(204));
        server.enqueue(file("new", "\"v2\""));
        WebDavSyncTarget target = target(); SyncTarget.Remote remote = target.read();
        assertArrayEquals("old".getBytes(), remote.bytes); assertTrue(target.hasStrongEtag());
        target.write("new".getBytes(), remote.tag);
        assertNotNull(server.takeRequest().getHeader("Authorization"));
        RecordedRequest put = server.takeRequest(); assertEquals("PUT", put.getMethod());
        assertEquals("\"v1\"", put.getHeader("If-Match"));
    }
    @Test public void missingUsesCreateCondition() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(404)); server.enqueue(new MockResponse().setResponseCode(201));
        server.enqueue(file("new", "\"v1\""));
        WebDavSyncTarget target = target(); assertNull(target.read().tag); target.write("new".getBytes(), null);
        server.takeRequest(); assertEquals("*", server.takeRequest().getHeader("If-None-Match"));
    }
    @Test public void preconditionFails() {
        server.enqueue(new MockResponse().setResponseCode(412));
        assertThrows(SyncConflictException.class, () -> target().write(new byte[0], "etag:\"a\""));
    }
    @Test public void authFailsSafely() {
        server.enqueue(new MockResponse().setResponseCode(401).setBody("secret"));
        IOException e = assertThrows(SyncAuthException.class, () -> target().read());
        assertFalse(e.toString().contains("secret")); assertNull(e.getCause());
    }
    @Test public void redirectNeverContactsOtherHost() throws Exception {
        try (MockWebServer other = new MockWebServer()) {
            other.start(); server.enqueue(new MockResponse().setResponseCode(302).setHeader("Location", other.url("/token")));
            assertEquals("Redirect rejected", assertThrows(SyncTransportException.class, () -> target().read()).getMessage());
            assertEquals(0, other.getRequestCount());
        }
    }
    @Test public void invalidEndpointsNeverConnect() {
        for (String endpoint : new String[]{"http://localhost/", "https://alice:secret@localhost/", "https://localhost/?secret", "https://localhost/#secret"}) {
            WebDavSyncTarget t = new WebDavSyncTarget(Uri.parse(endpoint), "alice", "secret".toCharArray());
            IOException e = assertThrows(IOException.class, t::read); assertFalse(e.toString().contains("secret"));
        }
        assertEquals(0, server.getRequestCount());
    }
    @Test public void unknownCertificateRejected() {
        WebDavSyncTarget t = new WebDavSyncTarget(Uri.parse(server.url("/").toString()), "alice", "secret".toCharArray());
        assertThrows(SyncTransportException.class, t::read);
        // Robolectric lacks AndroidCAStore: also exercise a real rejecting TLS handshake.
        WebDavSyncTarget platform = new WebDavSyncTarget(Uri.parse(server.url("/").toString()),
                "alice", "secret".toCharArray(),
                (javax.net.ssl.SSLSocketFactory) javax.net.ssl.SSLSocketFactory.getDefault());
        SyncTransportException failure = assertThrows(SyncTransportException.class, platform::read);
        assertTrue(failure.getMessage().contains("certificate invalid"));
        assertEquals(0, server.getRequestCount());
    }
    @Test public void missingGetEtagRejected() {
        server.enqueue(file("old", null));
        assertThrows(SyncUnsupportedServerException.class, () -> target().read());
    }
    @Test public void weakGetEtagRejected() {
        server.enqueue(file("old", "W/\"v1\""));
        assertThrows(SyncUnsupportedServerException.class, () -> target().read());
    }
    @Test public void emptyGetEtagRejected() {
        server.enqueue(file("old", ""));
        assertThrows(SyncUnsupportedServerException.class, () -> target().read());
    }
    @Test public void invalidExpectedTagsNeverSendPut() {
        for (String tag : new String[]{"hash:old", "etag:", "etag:W/\"v1\"", "etag:invalid"}) {
            assertThrows(SyncUnsupportedServerException.class, () -> target().write(new byte[0], tag));
        }
        assertEquals(0, server.getRequestCount());
    }
    @Test public void unsupportedPutEtagRejected() {
        for (String tag : new String[]{"", "W/\"v2\""}) {
            server.enqueue(new MockResponse().setResponseCode(204).setHeader("ETag", tag));
            assertThrows(SyncUnsupportedServerException.class,
                    () -> target().write("new".getBytes(), "etag:\"v1\""));
        }
    }
    @Test public void absentPutEtagRequiresStrongVerificationTag() {
        for (String tag : new String[]{null, "", "W/\"v2\""}) {
            server.enqueue(new MockResponse().setResponseCode(204));
            server.enqueue(file("new", tag));
            assertThrows(SyncUnsupportedServerException.class,
                    () -> target().write("new".getBytes(), "etag:\"v1\""));
        }
    }
    @Test public void strongPutEtagAndVerificationSucceed() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(204).setHeader("ETag", "\"v2\""));
        server.enqueue(file("new", "\"v2\""));
        target().write("new".getBytes(), "etag:\"v1\"");
        assertEquals("\"v1\"", server.takeRequest().getHeader("If-Match"));
        assertEquals("GET", server.takeRequest().getMethod());
    }
    @Test public void missingVerificationFileRejectedEvenForEmptyWrite() {
        server.enqueue(new MockResponse().setResponseCode(201));
        server.enqueue(new MockResponse().setResponseCode(404));
        assertThrows(SyncUnsupportedServerException.class, () -> target().write(new byte[0], null));
    }
    @Test public void verificationMismatchFails() {
        server.enqueue(new MockResponse().setResponseCode(204)); server.enqueue(file("wrong", "\"v2\""));
        assertThrows(IOException.class, () -> target().write("new".getBytes(), "etag:\"v1\""));
    }
    @Test public void permanentAndTransientStatuses() {
        for (int status : new int[]{403,409,507,423,429,500}) {
            server.enqueue(new MockResponse().setResponseCode(status));
            IOException e = assertThrows(IOException.class, () -> target().read());
            assertTrue(e.getMessage().contains("" + status)); assertFalse(e.getMessage().contains("secret"));
        }
    }
    @Test public void streamedOversizeRejected() {
        server.enqueue(new MockResponse().setChunkedBody(new okio.Buffer().write(new byte[8388609]), 8192));
        assertThrows(SyncTransportException.class, () -> target().read());
    }
    @Test public void advertisedOversizeRejected() {
        server.enqueue(new MockResponse().setHeader("Content-Length", 8388609));
        assertThrows(SyncTransportException.class, () -> target().read());
    }
}
