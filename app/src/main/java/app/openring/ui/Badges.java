package app.openring.ui;

import app.openring.R;

/** The picture for each badge name of {@link app.openring.core.analysis.Goals}. */
final class Badges {
    private Badges() {}

    static int of(String name) {
        switch (name) {
            case "barbell":
                return R.drawable.ns_barbell;
            case "bars":
                return R.drawable.ns_bars;
            case "bed":
                return R.drawable.ns_bed;
            case "breakfast":
                return R.drawable.ns_breakfast;
            case "closed":
                return R.drawable.ns_closed;
            case "coffee":
                return R.drawable.ns_coffee;
            case "dinner":
                return R.drawable.ns_dinner;
            case "fibre":
                return R.drawable.ns_fibre;
            case "fine":
                return R.drawable.ns_fine;
            case "gauge":
                return R.drawable.ns_gauge;
            case "greens":
                return R.drawable.ns_greens;
            case "heart":
                return R.drawable.ns_heart;
            case "log":
                return R.drawable.ns_log;
            case "lunch":
                return R.drawable.ns_lunch;
            case "nocoffee":
                return R.drawable.ns_nocoffee;
            case "nowine":
                return R.drawable.ns_nowine;
            case "phone":
                return R.drawable.ns_phone;
            case "phoneoff":
                return R.drawable.ns_phoneoff;
            case "photo":
                return R.drawable.ns_photo;
            case "power":
                return R.drawable.ns_power;
            case "rest":
                return R.drawable.ns_rest;
            case "rice":
                return R.drawable.ns_rice;
            case "ring":
                return R.drawable.ns_ring;
            case "rings":
                return R.drawable.ns_rings;
            case "scale":
                return R.drawable.ns_scale;
            case "scroll":
                return R.drawable.ns_scroll;
            case "snack":
                return R.drawable.ns_snack;
            case "steady":
                return R.drawable.ns_steady;
            case "steps":
                return R.drawable.ns_steps;
            case "sync":
                return R.drawable.ns_sync;
            case "timer":
                return R.drawable.ns_timer;
            case "walk":
                return R.drawable.ns_walk;
            case "watch":
                return R.drawable.ns_watch;
            default:
                return R.drawable.ns_star;
        }
    }
}
