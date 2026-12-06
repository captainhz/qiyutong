package com.babeltower.app.pairing;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.*;
import javax.crypto.AEADBadTagException;
import org.junit.Test;
import static org.junit.Assert.*;

public class PairingChannelTest {
    private static final String CODE = "48271036";

    @Test public void savesOnlyAfterAnAuthenticatedApprovalAndCommitExchange() throws Exception {
        try (Peers peers = new Peers(socket -> {
            try (PairingChannel channel = PairingChannel.authenticate(socket, CODE.toCharArray(), false);
                 KeyTransfer keys = KeyTransfer.decode(channel.receive())) {
                assertArrayEquals(ascii("sample-qwen"), keys.beijing);
                assertArrayEquals(new byte[0], keys.doubao);
                channel.send(PairingChannel.APPROVED);
                assertTrue(channel.received(PairingChannel.COMMIT));
                channel.send(PairingChannel.SAVED);
            }
        }); PairingChannel client = PairingChannel.authenticate(peers.client, CODE.toCharArray(), true);
             KeyTransfer keys = new KeyTransfer(ascii("sample-qwen"), new byte[0])) {
            client.send(keys.encode());
            assertTrue(client.received(PairingChannel.APPROVED));
            client.send(PairingChannel.COMMIT);
            assertTrue(client.received(PairingChannel.SAVED));
            peers.check();
        }
    }

    @Test public void aWrongCodePreventsBothEndpointsFromCompletingAuthentication() throws Exception {
        try (Peers peers = new Peers(socket -> {
            assertThrows(Exception.class, () -> PairingChannel.authenticate(socket, CODE.toCharArray(), false));
        })) {
            assertThrows(Exception.class, () -> PairingChannel.authenticate(peers.client, "48271037".toCharArray(), true));
            peers.check();
        }
    }

    @Test public void anAlteredFrameFailsAuthenticationBeforeAnyKeyCanBeDecoded() throws Exception {
        try (Peers peers = new Peers(socket -> {
            try (PairingChannel channel = PairingChannel.authenticate(socket, CODE.toCharArray(), false)) {
                assertThrows(AEADBadTagException.class, channel::receive);
            }
        }); PairingChannel client = PairingChannel.authenticate(peers.client, CODE.toCharArray(), true)) {
            peers.client.alter = true;
            client.send(ascii("sample-only"));
            peers.check();
        }
    }

    @Test public void malformedPayloadAndTokenPlanKeyAreRejectedAndCleared() throws Exception {
        byte[] trailing = new byte[]{0, 1, 'a', 0, 0, 'x'};
        assertThrows(IOException.class, () -> KeyTransfer.decode(trailing));
        assertArrayEquals(new byte[trailing.length], trailing);
        byte[] wrongPlatform = ascii("sk-sp-sample");
        assertThrows(IOException.class, () -> new KeyTransfer(wrongPlatform, new byte[0]));
        assertArrayEquals(new byte[wrongPlatform.length], wrongPlatform);
        assertThrows(IOException.class, () -> new KeyTransfer(new byte[0], new byte[0]));
    }

    private static byte[] ascii(String value) { return value.getBytes(StandardCharsets.US_ASCII); }

    private interface Device { void run(Socket socket) throws Exception; }

    private static final class Peers implements AutoCloseable {
        final ServerSocket listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        final ExecutorService executor = Executors.newSingleThreadExecutor();
        final AlterableSocket client = new AlterableSocket();
        final Future<?> result;

        Peers(Device device) throws Exception {
            result = executor.submit(() -> {
                try (Socket socket = listener.accept()) {
                    socket.setSoTimeout(5000);
                    device.run(socket);
                }
                return null;
            });
            client.connect(new InetSocketAddress("127.0.0.1", listener.getLocalPort()));
            client.setSoTimeout(5000);
        }

        void check() throws Exception { result.get(5, TimeUnit.SECONDS); }
        @Override public void close() throws IOException {
            client.close();
            listener.close();
            executor.shutdownNow();
        }
    }

    private static final class AlterableSocket extends Socket {
        boolean alter;

        @Override public OutputStream getOutputStream() throws IOException {
            return new FilterOutputStream(super.getOutputStream()) {
                @Override public void write(byte[] value, int offset, int count) throws IOException {
                    if (alter && count > 2) {
                        byte[] changed = Arrays.copyOfRange(value, offset, offset + count);
                        changed[0] ^= 1;
                        out.write(changed);
                        alter = false;
                    } else out.write(value, offset, count);
                }
            };
        }
    }
}
