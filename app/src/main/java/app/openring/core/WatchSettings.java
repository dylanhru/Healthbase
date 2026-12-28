package app.openring.core;

/** The settings of the watch app, the same here and in Healthbase. Written by tools/watch_settings.py: change them there. */
public final class WatchSettings {
    private WatchSettings() {}

    public static final String[] GROUPS = {"Notifications", "Reminders", "Dictation", "Workouts", "Connection"};
    /** Key, group, kind (switch, time, number, choice), starting value, smallest, largest, title, note, options or unit. A time is minutes from midnight, 0 is off. */
    public static final String[][] ALL = {
        {"w_on", "0", "switch", "1", "0", "1", "Notifications on the watch", "The main switch for everything below. Off means the watch app never buzzes by itself.", ""},
        {"w_sorted", "0", "choice", "2", "0", "2", "After a note is sorted", "Shows what your Mac logged from what you said, with a button to take it back.", "Never|Only when something is missing|Always"},
        {"w_buzz", "0", "choice", "1", "0", "2", "Vibration", "How notifications, the rest timer and the microphone feel on your wrist.", "None|Gentle|Strong"},
        {"w_quiet_from", "0", "time", "1290", "0", "1439", "Quiet from", "Nothing buzzes from this time on. Off means no quiet hours.", ""},
        {"w_quiet_to", "0", "time", "420", "0", "1439", "Quiet until", "Reminders due in the quiet hours are left out, not saved up.", ""},
        {"w_later", "0", "number", "30", "5", "180", "Remind me later", "How long the Later button on a reminder waits.", "minutes"},
        {"w_breakfast", "1", "time", "570", "0", "1439", "Breakfast", "Asks what you had when no food is logged yet today.", ""},
        {"w_lunch", "1", "time", "840", "0", "1439", "Lunch", "Asks when nothing was logged in the three hours before.", ""},
        {"w_dinner", "1", "time", "1200", "0", "1439", "Dinner", "Asks when nothing was logged in the three hours before.", ""},
        {"w_fibre", "1", "time", "1020", "0", "1439", "Fibre check", "Says how many grams are still to go today, and what would cover them.", ""},
        {"w_coffee", "1", "number", "30", "0", "180", "Last coffee", "Minutes before the time caffeine starts to cost you sleep. 0 is off. Skipped once you mark the last one.", "minutes"},
        {"w_train", "1", "number", "30", "0", "180", "Workout", "Minutes before your planned session. 0 is off. Skipped when you trained or marked a rest day.", "minutes"},
        {"w_steps", "1", "time", "0", "0", "1439", "Steps check", "Says how many steps are left of your goal.", ""},
        {"w_weight", "1", "time", "0", "0", "1439", "Weigh yourself", "Skipped when a weight is logged already that day.", ""},
        {"w_weight_day", "1", "choice", "1", "0", "7", "Weighing day", "Which day the weight reminder comes.", "Every day|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday"},
        {"w_pressure", "1", "time", "0", "0", "1439", "Blood pressure", "Skipped when a reading is logged already that day.", ""},
        {"w_stress", "1", "time", "0", "0", "1439", "How do you feel?", "One tap for your stress of the day. Skipped when it is logged.", ""},
        {"w_send", "2", "number", "4", "0", "15", "Send by itself after", "Seconds you can still read and change a note before it goes. 0 waits for your tap.", "seconds"},
        {"w_listen", "2", "switch", "0", "0", "1", "Listen when the app opens", "Starts the microphone at once. The separate Tell Healthbase icon always does.", ""},
        {"w_rest", "3", "number", "120", "0", "600", "Rest between sets", "Starts by itself after each set and buzzes at the end. 0 is off.", "seconds"},
        {"w_hr", "3", "switch", "1", "0", "1", "Heart rate during workouts", "Read straight from the watch and shown on the Live page. Uses more battery.", ""},
        {"w_awake", "3", "switch", "1", "0", "1", "Keep the screen on in a workout", "Dims, but stays readable between sets.", ""},
        {"w_sync", "4", "number", "30", "15", "240", "Look for news every", "How often the watch asks your phone in the background. Opening the app or sending a note always connects at once.", "minutes"},
    };

    public static int start(String key) {
        for (String[] s : ALL) if (s[0].equals(key)) return Integer.parseInt(s[3]);
        throw new IllegalArgumentException(key);
    }
}
