package com.babeltower.desktop;

import com.babeltower.app.pairing.KeyTransfer;
import com.babeltower.app.pairing.PairingChannel;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import javax.swing.*;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;
import javax.swing.text.DefaultEditorKit;

public final class MacSetup {
    private final JFrame window = new JFrame("祺语通 · USB 凭据配置");
    private final JPasswordField code = new JPasswordField(22);
    private final JPasswordField qwen = new JPasswordField(22);
    private final JPasswordField doubao = new JPasswordField(22);
    private final JButton send = new JButton("加密发送");
    private final JButton cancel = new JButton("取消传输");
    private final JLabel status = new JLabel("请用 USB 连接办公本并打开配对页。");
    private final String adb;
    private Transfer transfer;
    private boolean closing;

    private MacSetup(String adb) {
        this.adb = adb;
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                if (transfer == null) window.dispose();
                else { closing = true; cancelTransfer(); }
            }
        });
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
        GridBagConstraints row = new GridBagConstraints();
        row.gridx = 0;
        row.fill = GridBagConstraints.HORIZONTAL;
        row.weightx = 1;
        row.insets = new Insets(4, 0, 4, 0);
        panel.add(new JLabel("在办公本上打开「设置 → 从电脑配置 Key」。"), row);
        field(panel, row, "8 位配对码", code, 8);
        field(panel, row, "千问 · 百炼北京", qwen, PairingChannel.MAX_KEY_LENGTH + 2);
        field(panel, row, "豆包同声传译 2.0", doubao, PairingChannel.MAX_KEY_LENGTH + 2);
        panel.add(new JLabel("留空的引擎保留已有凭据。"), row);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        cancel.setEnabled(false);
        cancel.addActionListener(e -> cancelTransfer());
        send.addActionListener(e -> sendKeys());
        buttons.add(cancel);
        buttons.add(send);
        panel.add(buttons, row);
        panel.add(status, row);
        window.setContentPane(panel);
        window.getRootPane().setDefaultButton(send);
        window.pack();
        window.setMinimumSize(new Dimension(480, window.getHeight()));
        window.setLocationRelativeTo(null);
        window.setVisible(true);
    }

    private static void field(JPanel panel, GridBagConstraints row, String name, JPasswordField input, int max) {
        JLabel label = new JLabel(name);
        label.setLabelFor(input);
        input.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_V,
                Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()), DefaultEditorKit.pasteAction);
        panel.add(label, row);
        panel.add(input, row);
        ((AbstractDocument) input.getDocument()).setDocumentFilter(new DocumentFilter() {
            @Override public void replace(FilterBypass fb, int offset, int length, String text, AttributeSet attrs)
                    throws BadLocationException {
                if (text == null || fb.getDocument().getLength() - length + text.length() <= max)
                    super.replace(fb, offset, length, text, attrs);
                else Toolkit.getDefaultToolkit().beep();
            }

            @Override public void insertString(FilterBypass fb, int offset, String text, AttributeSet attrs)
                    throws BadLocationException {
                replace(fb, offset, 0, text, attrs);
            }
        });
    }

    private void sendKeys() {
        if (transfer != null) return;
        char[] pin = code.getPassword();
        byte[] first = new byte[0], second = new byte[0];
        try {
            if (pin.length != 8) throw new IOException();
            for (char digit : pin) if (digit < '0' || digit > '9') throw new IOException();
            first = readKey(qwen);
            second = readKey(doubao);
            KeyTransfer keys = new KeyTransfer(first, second);
            transfer = new Transfer(pin, keys);
            code.setText("");
            qwen.setText("");
            doubao.setText("");
            send.setEnabled(false);
            cancel.setEnabled(true);
            status.setText("正在通过 USB 配对…");
            transfer.execute();
        } catch (IOException e) {
            Arrays.fill(pin, '\0');
            Arrays.fill(first, (byte) 0);
            Arrays.fill(second, (byte) 0);
            status.setText("请检查 8 位配对码和至少一项有效的凭据。");
        }
    }

    private static byte[] readKey(JPasswordField field) throws IOException {
        char[] chars = field.getPassword();
        try {
            int start = 0, end = chars.length;
            while (start < end && chars[start] <= ' ') start++;
            while (end > start && chars[end - 1] <= ' ') end--;
            for (int i = start; i < end; i++) if (chars[i] < 33 || chars[i] > 126) throw new IOException();
            byte[] key = new byte[end - start];
            for (int i = 0; i < key.length; i++) key[i] = (byte) chars[start + i];
            return key;
        } finally { Arrays.fill(chars, '\0'); }
    }

    private void cancelTransfer() {
        if (transfer == null) return;
        transfer.stop();
        cancel.setEnabled(false);
        status.setText("正在关闭 USB 连接…");
    }

    private String adb(String... arguments) throws Exception {
        String[] command = new String[arguments.length + 2];
        command[0] = adb;
        command[1] = "-d";
        System.arraycopy(arguments, 0, command, 2, arguments.length);
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        try {
            if (!process.waitFor(8, TimeUnit.SECONDS) || process.exitValue() != 0) throw new IOException();
            return new String(process.getInputStream().readNBytes(256), StandardCharsets.US_ASCII).trim();
        } finally { process.destroyForcibly(); }
    }

    private final class Transfer extends SwingWorker<String, Void> {
        private final char[] pin;
        private final KeyTransfer keys;
        private final Socket socket = new Socket();
        private volatile boolean stopped;

        Transfer(char[] pin, KeyTransfer keys) { this.pin = pin; this.keys = keys; }

        void stop() {
            stopped = true;
            try { socket.close(); } catch (IOException ignored) {}
        }

        @Override protected String doInBackground() {
            String port = null;
            boolean commitAttempted = false;
            try (Socket connection = socket; KeyTransfer request = keys) {
                String forwarded = adb("forward", "--no-rebind", "tcp:0", "tcp:" + PairingChannel.PORT);
                if (!forwarded.matches("[0-9]{1,5}")) throw new IOException();
                port = forwarded;
                connection.connect(new InetSocketAddress("127.0.0.1", Integer.parseInt(port)), 3000);
                connection.setSoTimeout(8000);
                try (PairingChannel channel = PairingChannel.authenticate(connection, pin, true)) {
                    byte[] payload = request.encode();
                    try { channel.send(payload); }
                    finally { Arrays.fill(payload, (byte) 0); request.close(); }
                    SwingUtilities.invokeLater(() -> {
                        if (!stopped) status.setText("请在办公本上核对引擎并点击「加密保存」。");
                    });
                    connection.setSoTimeout(PairingChannel.LIFETIME_MS + 5000);
                    if (!channel.received(PairingChannel.APPROVED) || stopped) throw new IOException();
                    commitAttempted = true;
                    channel.send(PairingChannel.COMMIT);
                    connection.setSoTimeout(10000);
                    if (channel.received(PairingChannel.SAVED)) return "办公本已确认加密保存。";
                    return "设备报告保存失败，请在办公本上核对。";
                }
            } catch (Exception e) {
                if (commitAttempted) return "保存回执未收到，请在办公本上核对结果。";
                if (stopped) return "传输已取消。";
                return "配对未完成，请检查 USB 连接与配对码。";
            } finally {
                Arrays.fill(pin, '\0');
                if (port != null) try { adb("forward", "--remove", "tcp:" + port); } catch (Exception ignored) {}
            }
        }

        @Override protected void done() {
            transfer = null;
            cancel.setEnabled(false);
            send.setEnabled(true);
            try { status.setText(get()); }
            catch (Exception e) { status.setText("配对未完成。"); }
            if (closing) window.dispose();
        }
    }

    public static void main(String[] args) {
        String adb = args.length == 0 ? "adb" : args[0];
        SwingUtilities.invokeLater(() -> new MacSetup(adb));
    }
}
