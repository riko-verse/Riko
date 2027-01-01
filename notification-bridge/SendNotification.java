import java.nio.file.*;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Encrypt a notice into notifications.json.
 *  Usage: RIKO_NOTIFY_KEY=<base64 32B> java SendNotification.java "Title" "Body" [priority] */
public class SendNotification {
    static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }
    public static void main(String[] args) throws Exception {
        byte[] key = Base64.getDecoder().decode(System.getenv("RIKO_NOTIFY_KEY"));
        int priority = args.length > 2 ? Integer.parseInt(args[2]) : 1;
        String title = System.getenv().getOrDefault("NOTIFY_TITLE", args[0]);
        String body = System.getenv().getOrDefault("NOTIFY_BODY", args[1]);
        String plain = "{\"title\":\"" + esc(title) + "\",\"body\":\"" + esc(body)
            + "\",\"priority\":" + priority + ",\"time\":" + System.currentTimeMillis() + "}";
        byte[] iv = new byte[12]; new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        byte[] data = c.doFinal(plain.getBytes("UTF-8"));
        byte[] idb = new byte[8]; new SecureRandom().nextBytes(idb);
        StringBuilder id = new StringBuilder();
        for (byte b : idb) id.append(String.format("%02x", b));
        String entry = "{\"id\":\"" + id + "\",\"iv\":\"" + Base64.getEncoder().encodeToString(iv)
            + "\",\"data\":\"" + Base64.getEncoder().encodeToString(data) + "\"}";
        Path p = Paths.get("notifications.json");
        String cur = Files.exists(p) ? Files.readString(p).trim() : "{\"messages\":[]}";
        String msgs = cur.substring(cur.indexOf('[') + 1, cur.lastIndexOf(']')).trim();
        // keep last 49 entries (entries contain no nested brackets)
        String[] parts = msgs.isEmpty() ? new String[0] : msgs.split("(?<=\\}),(?=\\{)");
        StringBuilder out = new StringBuilder("{\"messages\":[");
        for (int i = Math.max(0, parts.length - 49); i < parts.length; i++) {
            if (out.length() > 13) out.append(',');
            out.append(parts[i]);
        }
        if (out.length() > 13) out.append(',');
        out.append(entry).append("]}");
        Files.writeString(p, out.toString());
        System.out.println("queued: " + title);
    }
}
