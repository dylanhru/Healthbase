package app.openring.core.analysis;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** The pages and days that were open one after another, for the back and forward arrows. */
public final class Trail {
    /** Days left again this soon were only passed on the way to another one. */
    static final long PASSING = 1500;
    static final int MOST = 50;

    public static final class Stop {
        public int tab, y;
        public LocalDate date;
        /** No day was picked: the page follows the newest day. */
        public boolean auto;
        /** What was open inside the page, null for the page itself. */
        public Object inside;
        /** Whatever the page needs to be opened again like this. */
        public Object state;
        /** Milliseconds. */
        public long at;
        boolean step;

        boolean same(Stop o) {
            if (tab != o.tab || (inside == null) != (o.inside == null)) return false;
            return inside != null ? inside.equals(o.inside) : auto && o.auto || date.equals(o.date);
        }
    }

    private final List<Stop> stops = new ArrayList<Stop>();
    private int at;

    public boolean older() {
        return at > 0;
    }

    public boolean newer() {
        return at + 1 < stops.size();
    }

    /** Remembers how far down the open page was read. */
    public void read(int y) {
        if (!stops.isEmpty()) stops.get(at).y = y;
    }

    /** Notes what is open now behind what it was opened from. */
    public void arrived(Stop now) {
        if (stops.isEmpty()) {
            stops.add(now);
            return;
        }
        Stop from = stops.get(at);
        if (now.same(from)) {
            from.date = now.date;
            from.auto = now.auto;
            from.state = now.state;
            return;
        }
        while (newer()) stops.remove(stops.size() - 1);
        now.step = now.tab == from.tab && now.inside == null && from.inside == null;
        if (now.step && from.step && now.at - from.at < PASSING) {
            stops.remove(at--);
            if (now.same(stops.get(at))) return; // back where the stepping began
        }
        stops.add(now);
        at++;
        if (stops.size() > MOST) {
            stops.remove(0);
            at--;
        }
    }

    /** One back (-1) or forward (1); null when there is nothing on that side. */
    public Stop go(int by) {
        if (at + by < 0 || at + by >= stops.size()) return null;
        at += by;
        stops.get(at).step = false; // chosen, not passed
        return stops.get(at);
    }
}
