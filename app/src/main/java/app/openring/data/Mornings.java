package app.openring.data;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.openring.core.analysis.NorthStar;

/**
 * The first appointment of each coming morning, from the calendars on this phone, so the sleep goal gets you up
 * in time. Off until switched on. Reads only, and only what starts between 4 am and noon. All day events,
 * events you declined and time marked as free do not count.
 */
public final class Mornings {
    private Mornings() {}

    /** Read by Healthbase on the Mac (mornings.py). */
    public static final String CSV = "open-ring-mornings.csv";
    private static final int FROM = 240, TO = 720, DAYS = 7;

    public static final class Cal {
        public long id;
        public String name, account;
        /** The account's own calendar, and not one of a colleague, a team or the public holidays. */
        public boolean own, on;
    }

    public static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean on(Context c) {
        return Prefs.of(c).mornings() && allowed(c);
    }

    /** Every calendar on this phone. Without a choice of your own, only each account's own calendar is on. */
    public static List<Cal> calendars(Context c) {
        List<Cal> out = new ArrayList<Cal>();
        if (!allowed(c)) return out;
        String picked = Prefs.of(c).morningCalendars();
        Set<String> ids = new HashSet<String>();
        if (picked != null) for (String s : picked.split(",")) ids.add(s);
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI, new String[] {CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.OWNER_ACCOUNT}, null, null, CalendarContract.Calendars.ACCOUNT_NAME);
            while (cur != null && cur.moveToNext()) {
                Cal k = new Cal();
                k.id = cur.getLong(0);
                k.name = cur.getString(1) == null ? "Calendar" : cur.getString(1);
                k.account = cur.getString(2) == null ? "" : cur.getString(2);
                k.own = k.account.equalsIgnoreCase(cur.getString(3));
                k.on = picked == null ? k.own : ids.contains(String.valueOf(k.id));
                out.add(k);
            }
        } catch (RuntimeException e) {
            // a calendar app that does not answer: as if there were none
        } finally {
            if (cur != null) cur.close();
        }
        return out;
    }

    /** The first appointment of this day, or null. */
    public static NorthStar.Morning first(Context c, LocalDate day) {
        if (Prefs.of(c).demo()) return new NorthStar.Morning(450, 390, "Team breakfast");
        if (!on(c)) return null;
        Set<Long> use = new HashSet<Long>();
        for (Cal k : calendars(c)) if (k.on) use.add(k.id);
        ZoneId z = ZoneId.systemDefault();
        long from = day.atTime(FROM / 60, 0).atZone(z).toInstant().toEpochMilli(), to = day.atTime(TO / 60, 0).atZone(z).toInstant().toEpochMilli();
        Uri.Builder u = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(u, from);
        ContentUris.appendId(u, to);
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(u.build(), new String[] {CalendarContract.Instances.BEGIN, CalendarContract.Instances.TITLE, CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.ALL_DAY,
                    CalendarContract.Instances.SELF_ATTENDEE_STATUS, CalendarContract.Instances.AVAILABILITY, CalendarContract.Instances.STATUS}, null, null, CalendarContract.Instances.BEGIN);
            while (cur != null && cur.moveToNext()) {
                long at = cur.getLong(0);
                if (at < from || at >= to || !use.contains(cur.getLong(2)) || cur.getInt(3) == 1) continue;
                if (cur.getInt(4) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED || cur.getInt(5) == CalendarContract.Events.AVAILABILITY_FREE) continue;
                if (!cur.isNull(6) && cur.getInt(6) == CalendarContract.Events.STATUS_CANCELED) continue;
                ZonedDateTime t = Instant.ofEpochMilli(at).atZone(z);
                int m = t.getHour() * 60 + t.getMinute();
                String title = cur.getString(1) == null ? "" : cur.getString(1).replaceAll("\\s+", " ").trim();
                if (title.length() > 60) title = title.substring(0, 60).trim() + "\u2026";
                return new NorthStar.Morning(m, Math.max(0, m - Prefs.of(c).morningLead()), title.isEmpty() ? "Busy" : title);
            }
        } catch (RuntimeException e) {
            // the permission was taken back, or the calendar app does not answer
        } finally {
            if (cur != null) cur.close();
        }
        return null;
    }

    static void csv(Context c, OutputStream os) throws Exception {
        StringBuilder sb = new StringBuilder("day,start,up,title\n");
        LocalDate today = LocalDate.now();
        for (int i = 0; i <= DAYS && !Prefs.of(c).demo(); i++) {
            NorthStar.Morning m = first(c, today.plusDays(i));
            if (m != null) sb.append(today.plusDays(i)).append(',').append(m.start).append(',').append(m.up).append(',').append(m.title).append('\n');
        }
        os.write(sb.toString().getBytes(StandardCharsets.UTF_8));
    }
}
