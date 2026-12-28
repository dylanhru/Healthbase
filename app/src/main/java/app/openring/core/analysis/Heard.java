package app.openring.core.analysis;

/** What a dictated note says so far: the words that were there, the stretches already finished, and the one still being spoken. */
public final class Heard {
    private String kept = "", live = "";

    /** Listening begins behind what is already written. */
    public void begin(String written) {
        kept = written == null ? "" : written.replaceAll("\\s+$", "");
        live = "";
    }

    /** A first idea of the stretch being spoken; the next one replaces it. An empty one keeps the last. */
    public void maybe(String words) {
        if (words != null && !words.trim().isEmpty()) live = words.trim();
    }

    /** The stretch is finished: {@code words}, or what was heard last when nothing better came. */
    public void sure(String words) {
        maybe(words);
        kept = text();
        live = "";
    }

    public String text() {
        return live.isEmpty() ? kept : kept.isEmpty() ? live : kept + " " + live;
    }
}
