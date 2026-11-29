package minerefinehud.server;

import java.util.regex.Pattern;

/**
 * Plain text out of what the server sends: colour codes and invisible padding taken off, small
 * capitals read as letters. No Minecraft types.
 */
public final class ServerText {

    private static final Pattern FORMATTING = Pattern.compile("[§&][0-9A-Fa-fK-Ok-oRr]");

    private static final Pattern TRAILING_INVISIBLE = Pattern.compile("[\\s\\p{Cf}\\p{Co}]+$");

    private ServerText() {
    }

    /**
     * The server writes headings in small capitals, "ᴍɪɴᴇʀᴇғɪɴᴇ", some of them borrowed from other
     * alphabets (the "ғ" there is Cyrillic). These become plain letters, so "ᴍɪɴᴇʀᴇғɪɴᴇ" reads as
     * "minerefine".
     */
    private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰғɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱѕᴛᴜᴠᴡʏᴢ";
    private static final String SMALL_CAPS_PLAIN = "abcdeffghijklmnopqrsstuvwyz";

    public static String plainLetters(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int at = SMALL_CAPS.indexOf(c);
            out.append(at >= 0 ? SMALL_CAPS_PLAIN.charAt(at) : c);
        }
        return out.toString();
    }

    /**
     * Only the small capitals become capitals, plain letters stay as they are: "ʀᴜɪɴʙᴏᴜɴᴅ" reads
     * as "RUINBOUND" while "Soulbound" stays "Soulbound". Small capitals have no x, and the server
     * borrows the Cyrillic one ("ᴀхᴇ" on fruit axes), so that is read as an X here too.
     */
    public static String smallCapsAsCapitals(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int at = SMALL_CAPS.indexOf(c);
            out.append(c == 'х' ? 'X' : at >= 0 ? Character.toUpperCase(SMALL_CAPS_PLAIN.charAt(at)) : c);
        }
        return out.toString();
    }

    public static String strip(String raw) {
        if (raw == null) {
            return "";
        }
        String s = FORMATTING.matcher(raw).replaceAll("");
        return TRAILING_INVISIBLE.matcher(s).replaceAll("").trim();
    }
}
