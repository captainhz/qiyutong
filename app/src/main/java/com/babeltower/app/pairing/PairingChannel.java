package com.babeltower.app.pairing;

import java.io.*;
import java.math.BigInteger;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.agreement.jpake.*;
import org.bouncycastle.crypto.generators.HKDFBytesGenerator;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.bouncycastle.crypto.params.HKDFParameters;

/** Both endpoints share the same bounded wire format. PAKE arithmetic is supplied by Bouncy Castle. */
public final class PairingChannel implements AutoCloseable {
    public static final int PORT = 37941;
    public static final int LIFETIME_MS = 120_000;
    public static final int MAX_KEY_LENGTH = 512;
    public static final byte APPROVED = 1, COMMIT = 2, SAVED = 3, SAVE_FAILED = 4;
    private static final int MAX_FRAME = 2048;
    private static final String DESKTOP = "Qiyutong USB desktop v1";
    private static final String DEVICE = "Qiyutong USB device v1";
    private final DataInputStream input;
    private final DataOutputStream output;
    private final byte[] sendKey, receiveKey;
    private long sent, received;

    private PairingChannel(DataInputStream input, DataOutputStream output, byte[] keys, boolean desktop) {
        this.input = input;
        this.output = output;
        byte[] fromDesktop = Arrays.copyOfRange(keys, 0, 32);
        byte[] fromDevice = Arrays.copyOfRange(keys, 32, 64);
        sendKey = desktop ? fromDesktop : fromDevice;
        receiveKey = desktop ? fromDevice : fromDesktop;
    }

    public static PairingChannel authenticate(Socket socket, char[] code, boolean desktop) throws Exception {
        if (code.length != 8) throw new IllegalArgumentException();
        for (char digit : code) if (digit < '0' || digit > '9') throw new IllegalArgumentException();
        DataInputStream in = new DataInputStream(socket.getInputStream());
        DataOutputStream out = new DataOutputStream(socket.getOutputStream());
        String own = desktop ? DESKTOP : DEVICE;
        String peer = desktop ? DEVICE : DESKTOP;
        JPAKEParticipant participant = new JPAKEParticipant(own, code);
        JPAKERound1Payload first = participant.createRound1PayloadToSend();
        BigInteger[] x1 = first.getKnowledgeProofForX1(), x2 = first.getKnowledgeProofForX2();
        writeIntegers(out, first.getGx1(), first.getGx2(), x1[0], x1[1], x2[0], x2[1]);
        BigInteger[] r1 = readIntegers(in, 6);
        participant.validateRound1PayloadReceived(new JPAKERound1Payload(peer, r1[0], r1[1],
                new BigInteger[]{r1[2], r1[3]}, new BigInteger[]{r1[4], r1[5]}));

        JPAKERound2Payload second = participant.createRound2PayloadToSend();
        BigInteger[] proof = second.getKnowledgeProofForX2s();
        writeIntegers(out, second.getA(), proof[0], proof[1]);
        BigInteger[] r2 = readIntegers(in, 3);
        participant.validateRound2PayloadReceived(new JPAKERound2Payload(peer, r2[0],
                new BigInteger[]{r2[1], r2[2]}));

        BigInteger material = participant.calculateKeyingMaterial();
        writeIntegers(out, participant.createRound3PayloadToSend(material).getMacTag());
        participant.validateRound3PayloadReceived(new JPAKERound3Payload(peer, readIntegers(in, 1)[0]), material);
        byte[] secret = material.toByteArray();
        byte[] keys = new byte[64];
        try {
            HKDFBytesGenerator hkdf = new HKDFBytesGenerator(new SHA256Digest());
            hkdf.init(new HKDFParameters(secret, null, "Qiyutong USB AES-GCM v1".getBytes(StandardCharsets.US_ASCII)));
            hkdf.generateBytes(keys, 0, keys.length);
            return new PairingChannel(in, out, keys, desktop);
        } finally {
            Arrays.fill(secret, (byte) 0);
            Arrays.fill(keys, (byte) 0);
        }
    }

    public void send(byte[] plaintext) throws IOException, GeneralSecurityException {
        if (plaintext.length > MAX_FRAME - 16) throw new IOException();
        byte[] encrypted = crypt(Cipher.ENCRYPT_MODE, sendKey, sent++, plaintext);
        output.writeShort(encrypted.length);
        output.write(encrypted);
        output.flush();
    }

    public byte[] receive() throws IOException, GeneralSecurityException {
        int length = input.readUnsignedShort();
        if (length < 16 || length > MAX_FRAME) throw new IOException();
        byte[] ciphertext = new byte[length];
        input.readFully(ciphertext);
        return crypt(Cipher.DECRYPT_MODE, receiveKey, received++, ciphertext);
    }

    public boolean received(byte expected) throws IOException, GeneralSecurityException {
        byte[] message = receive();
        try { return message.length == 1 && message[0] == expected; }
        finally { Arrays.fill(message, (byte) 0); }
    }

    public void send(byte status) throws IOException, GeneralSecurityException { send(new byte[]{status}); }

    private static byte[] crypt(int mode, byte[] key, long sequence, byte[] message) throws GeneralSecurityException {
        byte[] nonce = ByteBuffer.allocate(12).putInt(0).putLong(sequence).array();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        return cipher.doFinal(message);
    }

    private static void writeIntegers(DataOutputStream out, BigInteger... values) throws IOException {
        for (BigInteger value : values) {
            byte[] encoded = value.toByteArray();
            out.writeShort(encoded.length);
            out.write(encoded);
        }
        out.flush();
    }

    private static BigInteger[] readIntegers(DataInputStream in, int count) throws IOException {
        BigInteger[] values = new BigInteger[count];
        for (int i = 0; i < count; i++) {
            int length = in.readUnsignedShort();
            if (length < 1 || length > 385) throw new IOException();
            byte[] encoded = new byte[length];
            in.readFully(encoded);
            values[i] = new BigInteger(encoded);
            if (!Arrays.equals(encoded, values[i].toByteArray()) ||
                    (count != 1 && values[i].signum() < 0) ||
                    (count == 1 && length > 33)) throw new IOException();
        }
        return values;
    }

    @Override public void close() {
        Arrays.fill(sendKey, (byte) 0);
        Arrays.fill(receiveKey, (byte) 0);
    }
}
