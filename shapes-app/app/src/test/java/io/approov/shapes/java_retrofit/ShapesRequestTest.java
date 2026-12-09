package io.approov.shapes.java_retrofit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.Interceptor;
import okhttp3.OkHttpClient;
import retrofit2.Converter;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ShapesRequestTest {
    private static Retrofit retrofit(int port, OkHttpClient client) {
        return new Retrofit.Builder()
                .baseUrl("http://127.0.0.1:" + port + "/")
                .addConverterFactory(GsonConverterFactory.create())
                .client(client)
                .build();
    }

    private static Map<String, String> apiKey() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Api-Key", "key");
        return headers;
    }

    @Test
    public void everyTimeoutIs15Seconds() {
        OkHttpClient client = (OkHttpClient) ShapesRequest.withTimeout(retrofit(1, new OkHttpClient())).callFactory();
        assertEquals(15_000, client.connectTimeoutMillis());
        assertEquals(15_000, client.readTimeoutMillis());
        assertEquals(15_000, client.writeTimeoutMillis());
        assertEquals(15_000, client.callTimeoutMillis());
    }

    // The client from ApproovService adds the token in an interceptor: the copy with the timeouts keeps it
    @Test
    public void keepsInterceptorsAndConverters() {
        Interceptor interceptor = chain -> chain.proceed(chain.request());
        Retrofit original = retrofit(1, new OkHttpClient.Builder().addInterceptor(interceptor).build());
        Retrofit timed = ShapesRequest.withTimeout(original);
        OkHttpClient client = (OkHttpClient) timed.callFactory();
        assertEquals(1, client.interceptors().size());
        assertSame(interceptor, client.interceptors().get(0));
        assertEquals(original.baseUrl(), timed.baseUrl());
        Converter.Factory gson = null;
        for (Converter.Factory f : original.converterFactories()) {
            if (f instanceof GsonConverterFactory) gson = f;
        }
        assertNotNull(gson);
        assertTrue(timed.converterFactories().contains(gson));
    }

    // A server that accepts the connection and never answers: the read timeout fires, and the app shows "No response".
    @Test
    public void stalledServerIsNoResponse() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread accepter = new Thread(() -> {
                try {
                    server.accept();
                } catch (IOException ignored) {
                    // closed at the end of the test
                }
            });
            accepter.setDaemon(true);
            accepter.start();
            ShapesService service = ShapesRequest.withTimeout(retrofit(server.getLocalPort(), new OkHttpClient()), 1)
                    .create(ShapesService.class);
            long started = System.nanoTime();
            try {
                service.getShape(apiKey()).execute();
                fail("expected a timeout");
            } catch (IOException e) {
                long waited = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
                assertTrue(e instanceof InterruptedIOException);
                assertTrue("waited " + waited + " ms", waited >= 900 && waited <= 5_000);
                Outcome o = Outcome.fromFailure(e);
                assertEquals("No response", o.pill);
                assertEquals("The request timed out after 15 seconds.", o.body);
            }
            accepter.join(1_000);
        }
    }

    // runs on the test thread what the app runs on the main thread
    private final LinkedBlockingQueue<Runnable> mainThread = new LinkedBlockingQueue<>();
    private final List<String> logs = Collections.synchronizedList(new ArrayList<>());
    private final ShapesRequest requests = new ShapesRequest(mainThread::add, logs::add);

    private static final class Screen implements ShapesRequest.Receiver {
        final List<String> shown = new ArrayList<>();

        @Override
        public void showLoading(boolean hello, String path) {
            shown.add("loading " + path);
        }

        @Override
        public void showResult(String path, Outcome outcome) {
            StringBuilder s = new StringBuilder(outcome.pill);
            if (outcome.code != null) s.append(" ").append(outcome.code);
            s.append(" ").append(outcome.title);
            if (outcome.requestId != null) s.append(" ").append(outcome.requestId);
            shown.add(s.toString());
        }
    }

    // answers every connection with the status and body, and counts the requests and their header lines
    private static final class Server implements AutoCloseable {
        final ServerSocket socket = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        final AtomicInteger count = new AtomicInteger();
        final List<String> requestLines = Collections.synchronizedList(new ArrayList<>());

        Server() throws IOException {
            this("200 OK", "{\"shape\":\"Circle\",\"status\":\"Circle (api key protected)\"}", "");
        }

        Server(String status, String body, String extraHeaders) throws IOException {
            Thread thread = new Thread(() -> {
                while (true) {
                    try (Socket s = socket.accept()) {
                        count.incrementAndGet();
                        BufferedReader reader = new BufferedReader(
                                new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                        String line;
                        while ((line = reader.readLine()) != null && !line.isEmpty()) {
                            requestLines.add(line);
                        }
                        s.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Type: application/json\r\n"
                                + extraHeaders + "Content-Length: " + body.length()
                                + "\r\nConnection: close\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        break;
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
        }

        ShapesService service() {
            return ShapesRequest.withTimeout(retrofit(socket.getLocalPort(), new OkHttpClient()))
                    .create(ShapesService.class);
        }

        // the @GET path of getShape: /v1/shapes, or v3 or v5 once the tutorial changes it
        String shapesPath() {
            return Outcome.pathOf(service().getShape(apiKey()).request().url().toString());
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }

    private void runResult() throws InterruptedException {
        Runnable r = mainThread.poll(5, TimeUnit.SECONDS);
        assertNotNull("no result within 5 seconds", r);
        r.run();
    }

    @Test
    public void oneRequestAtATime() throws Exception {
        try (Server server = new Server()) {
            Screen screen = new Screen();
            requests.attach(screen);
            requests.start(server.service().getShape(apiKey()), false);
            requests.start(server.service().getShape(apiKey()), false);
            requests.start(server.service().hello(apiKey()), true);
            assertTrue(requests.isBusy());
            runResult();
            assertFalse(requests.isBusy());
            String path = server.shapesPath();
            assertEquals(Arrays.asList("loading " + path, "200 Circle"), screen.shown);
            assertEquals(1, server.count.get());
            assertEquals(Collections.singletonList("Shapes GET " + path + " 200 - -"), logs);
            assertTrue(server.requestLines.contains("Api-Key: key"));
        }
    }

    // Retrofit keeps the body of a rejection in errorBody(): the app still reads the error object
    @Test
    public void rejectionBodyIsRead() throws Exception {
        String body = "{\"status\":\"missing approov token\",\"error\":{\"code\":\"token_missing\","
                + "\"reason\":\"no token\",\"request_id\":\"abc\"}}";
        try (Server server = new Server("400 Bad Request", body, "")) {
            Screen screen = new Screen();
            requests.attach(screen);
            requests.start(server.service().getShape(apiKey()), false);
            runResult();
            String path = server.shapesPath();
            assertEquals(Arrays.asList("loading " + path, "400 token_missing No token abc"), screen.shown);
            assertEquals(Collections.singletonList("Shapes GET " + path + " 400 token_missing abc"), logs);
        }
    }

    // A body without a request ID: the X-Request-ID header gives it
    @Test
    public void requestIdFromHeader() throws Exception {
        try (Server server = new Server("404 Not Found", "Not Found", "X-Request-ID: xyz\r\n")) {
            requests.attach(new Screen());
            requests.start(server.service().getShape(apiKey()), false);
            runResult();
            assertEquals(Collections.singletonList("Shapes GET " + server.shapesPath() + " 404 - xyz"), logs);
        }
    }

    @Test
    public void helloIsConnected() throws Exception {
        try (Server server = new Server("200 OK", "Hello, World!", "")) {
            Screen screen = new Screen();
            requests.attach(screen);
            requests.start(server.service().hello(apiKey()), true);
            runResult();
            assertEquals(Arrays.asList("loading /hello", "200 Connected"), screen.shown);
        }
    }

    // A dark mode switch while the request is in flight: the new activity shows the loading state, then the result.
    @Test
    public void resultReachesTheNewActivity() throws Exception {
        try (Server server = new Server()) {
            Screen old = new Screen();
            requests.attach(old);
            requests.start(server.service().getShape(apiKey()), false);
            requests.detach(old);
            Screen recreated = new Screen();
            requests.attach(recreated);
            assertTrue(requests.isBusy());
            runResult();
            String path = server.shapesPath();
            assertEquals(Collections.singletonList("loading " + path), old.shown);
            assertEquals(Arrays.asList("loading " + path, "200 Circle"), recreated.shown);
        }
    }

    // The result comes back between onDestroy of the old activity and onCreate of the new one.
    @Test
    public void resultWaitsForTheNewActivity() throws Exception {
        try (Server server = new Server()) {
            Screen old = new Screen();
            requests.attach(old);
            requests.start(server.service().getShape(apiKey()), false);
            requests.detach(old);
            runResult();
            assertFalse(requests.isBusy());
            Screen recreated = new Screen();
            requests.attach(recreated);
            assertEquals(Collections.singletonList("200 Circle"), recreated.shown);
            Screen later = new Screen();
            requests.attach(later);
            assertTrue(later.shown.isEmpty());
        }
    }
}
