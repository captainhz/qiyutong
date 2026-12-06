package com.babeltower.app.pairing;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** The two destinations are fixed so a desktop request cannot alter provider settings. */
public final class KeyTransfer implements AutoCloseable {
    public final byte[] beijing, doubao;

    public KeyTransfer(byte[] beijing, byte[] doubao) throws IOException {
        this.beijing = beijing;
        this.doubao = doubao;
        if (!valid(beijing) || !valid(doubao) || beijing.length + doubao.length == 0 ||
                (beijing.length >= 6 && beijing[0]=='s' && beijing[1]=='k' &&
                        beijing[2]=='-' && beijing[3]=='s' && beijing[4]=='p' && beijing[5]=='-')) {
            close();
            throw new IOException();
        }
    }

    public byte[] encode() {
        return ByteBuffer.allocate(4 + beijing.length + doubao.length)
                .putShort((short) beijing.length).put(beijing)
                .putShort((short) doubao.length).put(doubao).array();
    }

    public static KeyTransfer decode(byte[] data) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(data);
        byte[] beijing = new byte[0];
        byte[] doubao = new byte[0];
        try {
            beijing = readKey(in);
            doubao = readKey(in);
            if (in.hasRemaining()) throw new IOException();
            return new KeyTransfer(beijing, doubao);
        } catch (IOException e) {
            Arrays.fill(beijing, (byte) 0);
            Arrays.fill(doubao, (byte) 0);
            throw e;
        } finally { Arrays.fill(data, (byte) 0); }
    }

    private static byte[] readKey(ByteBuffer in) throws IOException {
        if (in.remaining() < 2) throw new IOException();
        int length = (in.getShort() & 0xffff);
        if (length > PairingChannel.MAX_KEY_LENGTH || length > in.remaining()) throw new IOException();
        byte[] key = new byte[length];
        in.get(key);
        return key;
    }

    private static boolean valid(byte[] key) {
        if (key.length > PairingChannel.MAX_KEY_LENGTH) return false;
        for (byte value : key) if (value < 33 || value > 126) return false;
        return true;
    }

    @Override public void close() {
        Arrays.fill(beijing, (byte) 0);
        Arrays.fill(doubao, (byte) 0);
    }
}
