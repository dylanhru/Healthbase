"""The settings of the watch app, once for the phone and once for Healthbase on the Mac. Change them here, then run
python3 tools/watch_settings.py [path to healthbase/healthbase] to write core/WatchSettings.java and watch_settings.py."""
import json, pathlib, sys

G = ("Notifications", "Reminders", "Dictation", "Workouts", "Connection")
# key, group, kind (switch, time, number, choice), starting value, smallest, largest, title, note, options or unit. A time is minutes from midnight and 0 is off.
ALL = [
 ("w_on", 0, "switch", 1, 0, 1, "Notifications on the watch", "The main switch for everything below. Off means the watch app never buzzes by itself.", ""),
 ("w_sorted", 0, "choice", 2, 0, 2, "After a note is sorted", "Shows what your Mac logged from what you said, with a button to take it back.", "Never|Only when something is missing|Always"),
 ("w_buzz", 0, "choice", 1, 0, 2, "Vibration", "How notifications, the rest timer and the microphone feel on your wrist.", "None|Gentle|Strong"),
 ("w_quiet_from", 0, "time", 1290, 0, 1439, "Quiet from", "Nothing buzzes from this time on. Off means no quiet hours.", ""),
 ("w_quiet_to", 0, "time", 420, 0, 1439, "Quiet until", "Reminders due in the quiet hours are left out, not saved up.", ""),
 ("w_later", 0, "number", 30, 5, 180, "Remind me later", "How long the Later button on a reminder waits.", "minutes"),
 ("w_breakfast", 1, "time", 570, 0, 1439, "Breakfast", "Asks what you had when no food is logged yet today.", ""),
 ("w_lunch", 1, "time", 840, 0, 1439, "Lunch", "Asks when nothing was logged in the three hours before.", ""),
 ("w_dinner", 1, "time", 1200, 0, 1439, "Dinner", "Asks when nothing was logged in the three hours before.", ""),
 ("w_fibre", 1, "time", 1020, 0, 1439, "Fibre check", "Says how many grams are still to go today, and what would cover them.", ""),
 ("w_coffee", 1, "number", 30, 0, 180, "Last coffee", "Minutes before the time caffeine starts to cost you sleep. 0 is off. Skipped once you mark the last one.", "minutes"),
 ("w_train", 1, "number", 30, 0, 180, "Workout", "Minutes before your planned session. 0 is off. Skipped when you trained or marked a rest day.", "minutes"),
 ("w_steps", 1, "time", 0, 0, 1439, "Steps check", "Says how many steps are left of your goal.", ""),
 ("w_weight", 1, "time", 0, 0, 1439, "Weigh yourself", "Skipped when a weight is logged already that day.", ""),
 ("w_weight_day", 1, "choice", 1, 0, 7, "Weighing day", "Which day the weight reminder comes.", "Every day|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday"),
 ("w_pressure", 1, "time", 0, 0, 1439, "Blood pressure", "Skipped when a reading is logged already that day.", ""),
 ("w_stress", 1, "time", 0, 0, 1439, "How do you feel?", "One tap for your stress of the day. Skipped when it is logged.", ""),
 ("w_send", 2, "number", 4, 0, 15, "Send by itself after", "Seconds you can still read and change a note before it goes. 0 waits for your tap.", "seconds"),
 ("w_listen", 2, "switch", 0, 0, 1, "Listen when the app opens", "Starts the microphone at once. The separate Tell Healthbase icon always does.", ""),
 ("w_rest", 3, "number", 120, 0, 600, "Rest between sets", "Starts by itself after each set and buzzes at the end. 0 is off.", "seconds"),
 ("w_hr", 3, "switch", 1, 0, 1, "Heart rate during workouts", "Read straight from the watch and shown on the Live page. Uses more battery.", ""),
 ("w_awake", 3, "switch", 1, 0, 1, "Keep the screen on in a workout", "Dims, but stays readable between sets.", ""),
 ("w_sync", 4, "number", 30, 15, 240, "Look for news every", "How often the watch asks your phone in the background. Opening the app or sending a note always connects at once.", "minutes"),
]
assert len({a[0] for a in ALL}) == len(ALL) and all(a[4] <= a[3] <= a[5] for a in ALL)
root = pathlib.Path(__file__).resolve().parents[1]
q = lambda s: json.dumps(str(s), ensure_ascii=True)
java = "package app.openring.core;\n\n/** The settings of the watch app, the same here and in Healthbase. Written by tools/watch_settings.py: change them there. */\npublic final class WatchSettings {\n    private WatchSettings() {}\n\n"
java += "    public static final String[] GROUPS = {" + ", ".join(map(q, G)) + "};\n    /** Key, group, kind (switch, time, number, choice), starting value, smallest, largest, title, note, options or unit. A time is minutes from midnight, 0 is off. */\n    public static final String[][] ALL = {\n"
java += "".join("        {" + ", ".join(map(q, a)) + "},\n" for a in ALL) + "    };\n\n    public static int start(String key) {\n        for (String[] s : ALL) if (s[0].equals(key)) return Integer.parseInt(s[3]);\n        throw new IllegalArgumentException(key);\n    }\n}\n"
(root / "app/src/main/java/app/openring/core/WatchSettings.java").write_text(java, encoding="utf-8")
if len(sys.argv) > 1:
    py = '"""The settings of the watch app, the same on the phone. Written by tools/watch_settings.py of the phone app: change them there."""\n\nGROUPS = ' + repr(G) + "\n# key, group, kind (switch, time, number, choice), starting value, smallest, largest, title, note, options or unit. A time is minutes from midnight, 0 is off.\nALL = (\n" + "".join(f"    {a!r},\n" for a in ALL) + ")\nKEYS = {a[0]: (a[3], a[4], a[5]) for a in ALL}\n"
    (pathlib.Path(sys.argv[1]) / "watch_settings.py").write_text(py, encoding="utf-8")
print(len(ALL), "settings")
