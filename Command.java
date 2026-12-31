package com.me.jarvis;

/** Turns recognised speech into an action and its argument. Plain Java so it can be tested. */
public class Command {
    public static final String WAKE = "computer";
    public final String action, arg;

    private Command(String action, String arg) { this.action = action; this.arg = arg; }

    /** Returns null when the sentence does not start with the wake word. */
    public static Command parse(String heard) {
        String s = heard.toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9*#' ]", " ").replaceAll("\\s+", " ").trim();
        if (s.startsWith("hey ")) s = s.substring(4);
        if (!s.equals(WAKE) && !s.startsWith(WAKE + " ")) return null;
        s = s.substring(WAKE.length()).trim();
        switch (s) {
            case "go home": case "home": return new Command("home", "");
            case "go back": case "back": return new Command("back", "");
            case "recent apps": return new Command("recents", "");
            case "notifications": case "show notifications": return new Command("notifications", "");
            case "lock": case "lock phone": case "lock the phone": return new Command("lock", "");
            case "scroll down": return new Command("down", "");
            case "scroll up": return new Command("up", "");
            case "volume up": return new Command("louder", "");
            case "volume down": return new Command("quieter", "");
            case "stop listening": return new Command("stop", "");
            default: break;
        }
        for (String verb : new String[] {"open", "call", "tap", "type"}) {
            if (s.startsWith(verb + " ")) return new Command(verb, s.substring(verb.length() + 1));
        }
        return new Command("unknown", s);
    }
}
