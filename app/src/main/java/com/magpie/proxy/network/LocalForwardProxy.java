package com.magpie.proxy.network;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A loopback HTTP forward proxy for the native Magpie process.
 *
 * Android 17 may expose the VPN's DNS as ::1 to a pure-Go binary. This
 * process resolves names through Android's Java runtime instead, while the
 * native daemon only connects to 127.0.0.1.
 */
public final class LocalForwardProxy implements AutoCloseable {
    private static final int MAX_HEADER = 64 * 1024;

    private final Object lock = new Object();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final ExecutorService workers = Executors.newCachedThreadPool();
    private ServerSocket server;
    private Thread acceptThread;

    public synchronized String start() throws IOException {
        if (running.get() && server != null) {
            return url();
        }
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress("127.0.0.1", 0));
        server = socket;
        running.set(true);
        acceptThread = new Thread(this::acceptLoop, "MagpieLocalProxy");
        acceptThread.setDaemon(true);
        acceptThread.start();
        return url();
    }

    public String url() {
        ServerSocket current = server;
        if (current == null) {
            throw new IllegalStateException("proxy not started");
        }
        return "http://127.0.0.1:" + current.getLocalPort();
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket client = server.accept();
                workers.execute(() -> handle(client));
            } catch (IOException e) {
                if (running.get()) {
                    // A transient accept failure must not silently stop the
                    // proxy while Magpie is still running.
                    continue;
                }
                return;
            }
        }
    }

    private void handle(Socket client) {
        try (Socket clientSocket = client) {
            clientSocket.setSoTimeout(120_000);
            BufferedInputStream input = new BufferedInputStream(clientSocket.getInputStream());
            byte[] header = readHeader(input);
            if (header == null) return;

            String headerText = new String(header, StandardCharsets.ISO_8859_1);
            String[] lines = headerText.split("\\r\\n");
            if (lines.length == 0) return;
            String[] first = lines[0].split(" ");
            if (first.length < 3) return;
            String method = first[0];
            String target = first[1];

            if ("CONNECT".equalsIgnoreCase(method)) {
                Authority authority = Authority.parse(target);
                if (authority == null) {
                    writeError(clientSocket.getOutputStream(), 400, "Bad CONNECT target");
                    return;
                }
                try (Socket remote = connect(authority.host, authority.port)) {
                    clientSocket.getOutputStream().write(
                            "HTTP/1.1 200 Connection Established\r\n\r\n"
                                    .getBytes(StandardCharsets.ISO_8859_1));
                    clientSocket.getOutputStream().flush();
                    relay(clientSocket, remote);
                }
                return;
            }

            URI uri;
            try {
                uri = URI.create(target);
            } catch (IllegalArgumentException e) {
                writeError(clientSocket.getOutputStream(), 400, "Bad proxy target");
                return;
            }
            String host = uri.getHost();
            int port = uri.getPort() > 0 ? uri.getPort() : 80;
            if (host == null || host.isEmpty()) {
                writeError(clientSocket.getOutputStream(), 400, "Missing host");
                return;
            }

            try (Socket remote = connect(host, port)) {
                String path = uri.getRawPath();
                if (path == null || path.isEmpty()) path = "/";
                if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
                lines[0] = method + " " + path + " " + first[2];
                StringBuilder rewritten = new StringBuilder();
                for (String line : lines) {
                    if (line.toLowerCase(Locale.ROOT).startsWith("proxy-connection:")) {
                        continue;
                    }
                    rewritten.append(line).append("\r\n");
                }
                rewritten.append("\r\n");
                OutputStream remoteOut = remote.getOutputStream();
                remoteOut.write(rewritten.toString().getBytes(StandardCharsets.ISO_8859_1));
                remoteOut.flush();
                relay(clientSocket, remote);
            }
        } catch (Exception ignored) {
            // Each request is independent. Magpie reports its own upstream
            // error and can fail over to another provider.
        }
    }

    private Socket connect(String host, int port) throws IOException {
        Socket remote = new Socket();
        remote.setSoTimeout(120_000);
        remote.connect(new InetSocketAddress(host, port), 15_000);
        return remote;
    }

    private void relay(Socket client, Socket remote) throws IOException {
        Thread upstream = new Thread(
                () -> copy(client, remote),
                "MagpieProxyClientToUpstream");
        upstream.setDaemon(true);
        upstream.start();
        copy(remote, client);
        try {
            upstream.join(2_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void copy(Socket from, Socket to) {
        byte[] buffer = new byte[16 * 1024];
        try {
            InputStream input = from.getInputStream();
            OutputStream output = to.getOutputStream();
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
                output.flush();
            }
        } catch (IOException ignored) {
        } finally {
            try {
                to.shutdownOutput();
            } catch (IOException ignored) {
            }
        }
    }

    private byte[] readHeader(InputStream input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int matched = 0;
        int value;
        while ((value = input.read()) != -1) {
            bytes.write(value);
            if ((matched == 0 || matched == 2) && value == '\r') {
                matched++;
            } else if ((matched == 1 || matched == 3) && value == '\n') {
                matched++;
            } else {
                matched = value == '\r' ? 1 : 0;
            }
            if (matched == 4) {
                return bytes.toByteArray();
            }
            if (bytes.size() > MAX_HEADER) {
                throw new IOException("proxy header too large");
            }
        }
        return null;
    }

    private void writeError(OutputStream output, int status, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + " " + message + "\r\n"
                + "Content-Type: text/plain; charset=utf-8\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Connection: close\r\n\r\n";
        output.write(head.getBytes(StandardCharsets.ISO_8859_1));
        output.write(body);
        output.flush();
    }

    @Override
    public void close() {
        running.set(false);
        ServerSocket current = server;
        server = null;
        if (current != null) {
            try {
                current.close();
            } catch (IOException ignored) {
            }
        }
        workers.shutdownNow();
    }

    private static final class Authority {
        final String host;
        final int port;

        private Authority(String host, int port) {
            this.host = host;
            this.port = port;
        }

        static Authority parse(String value) {
            String text = value.trim();
            if (text.startsWith("[")) {
                int end = text.indexOf(']');
                if (end <= 1) return null;
                String host = text.substring(1, end);
                int port = 443;
                if (end + 1 < text.length() && text.charAt(end + 1) == ':') {
                    try {
                        port = Integer.parseInt(text.substring(end + 2));
                    } catch (NumberFormatException e) {
                        return null;
                    }
                }
                return new Authority(host, validPort(port));
            }
            int colon = text.lastIndexOf(':');
            if (colon <= 0 || colon == text.length() - 1) {
                return null;
            }
            try {
                return new Authority(
                        text.substring(0, colon),
                        validPort(Integer.parseInt(text.substring(colon + 1))));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        private static int validPort(int port) {
            return port > 0 && port <= 65535 ? port : -1;
        }
    }
}
