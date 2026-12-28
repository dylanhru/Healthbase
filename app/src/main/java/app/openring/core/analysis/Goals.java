package app.openring.core.analysis;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The picture of a North Star and what to do about it, both chosen from its words. The same lists as in Healthbase's badges.py: change both together. */
public final class Goals {
    private Goals() {}

    /** Words in the goal and the badge they mean; the first that fits wins. */
    static final String[][] RULES = {
            {"sync", "sync"}, {"in bed by", "bed"}, {"go to bed now", "bed"}, {" nap ", "bed"}, {"daylight", "fine"}, {"wind down", "rest"}, {"stretch for", "rest"}, {"move easily", "walk"},
            {"open healthbase", "phone"}, {"charge your", "watch"}, {"screens under", "phone"}, {"weigh yourself", "scale"}, {"easy walk", "walk"},
            {"minute walk", "walk"}, {" steps ", "steps"}, {"without alcohol", "nowine"}, {"breakfast", "breakfast"},
            {"have lunch", "lunch"}, {"a snack", "snack"}, {"dinner", "dinner"}, {"no more big meals", "closed"},
            {"log every meal", "photo"}, {"fibre", "fibre"}, {"rice, bread", "rice"},
            {"vegetables", "greens"}, {"last coffee", "coffee"}, {"pre-workout", "coffee"},
            {"every coffee", "coffee"}, {"caffeine", "nocoffee"}, {"screen away", "phoneoff"}, {"instagram", "scroll"},
            {"screen time", "phone"}, {"your phone as usual", "phone"}, {"measure your heart", "heart"},
            {"reps before", "gauge"}, {"hardest session", "power"}, {"finish ", "timer"},
            {"log your next", "log"}, {"rest ", "rest"}, {"take it easy", "rest"}, {"bent arm", "rings"},
            {"straight arm", "bars"}, {"shoulder", "barbell"}, {"do ", "barbell"}, {"watch", "watch"},
            {"ring", "ring"}};
    private static final Map<String, String[]> WAYS = new HashMap<String, String[]>();
    static {
        WAYS.put("bed", new String[] {"Set an alarm one hour before, as your sign to wind down.", "Charge your phone outside the bedroom.", "Dim the lights, take a warm shower and keep the room cool."});
        WAYS.put("ring", new String[] {"Put the ring on now, so you do not forget it later.", "Charge it while you shower or eat."});
        WAYS.put("rest", new String[] {"Walk for 20 to 30 minutes at an easy pace.", "Do 10 minutes of light wrist and shoulder mobility.", "Eat on time and go to bed early."});
        WAYS.put("power", new String[] {"Warm up for 10 minutes, wrists and shoulders included.", "Do your hardest exercise first, while you are fresh.", "Rest two to three minutes between hard sets."});
        WAYS.put("gauge", new String[] {"End each set while you could still do two more.", "Leave out the last set if your form slips."});
        WAYS.put("heart", new String[] {"Sit down with both feet on the floor.", "Wait for two minutes without talking.", "Then press Measure now on the Live data page."});
        WAYS.put("steps", new String[] {"Walk for 10 minutes after each meal. Three of those are about 3,000 steps.", "Take your phone calls walking.", "Park further away or get off one stop early."});
        WAYS.put("walk", new String[] {"Go straight after you eat.", "Take a flat loop close to home.", "Keep a pace at which you can still talk."});
        WAYS.put("watch", new String[] {"Put it on now, before you leave the house.", "Charge it while you shower or sit at your desk."});
        WAYS.put("rings", new String[] {"Open Train and press Start. The sets are filled in for you.", "Short on time? Do exercises 1 and 2 and leave the rest."});
        WAYS.put("timer", new String[] {"Open Train and press Start to go on where you stopped.", "Short on time? Do one more exercise and leave the rest."});
        WAYS.put("log", new String[] {"Open Train and press Start. The sets are filled in for you.", "Press Done after each exercise."});
        WAYS.put("photo", new String[] {"Write or say it in one sentence, such as two eggs on toast at 8 am.", "Add a photo to the same note when the portion is hard to describe."});
        WAYS.put("fibre", new String[] {"A cup of cooked lentils or beans has about 15 g.", "A bowl of porridge with berries has about 8 g.", "A pear or an apple with its skin has about 5 g."});
        WAYS.put("rice", new String[] {"Add a cup of cooked rice to lunch.", "Have two slices of wholegrain bread with dinner.", "Have a banana and a glass of milk between meals."});
        WAYS.put("greens", new String[] {"Put the vegetables on the plate first.", "Frozen vegetables are ready in five minutes.", "Start with a salad or a cup of vegetable soup."});
        WAYS.put("steady", new String[] {"Repeat the meals that worked for you this week.", "Keep the fruit, vegetables and wholegrains in them."});
        WAYS.put("scale", new String[] {"Put the scale where you see it first thing.", "Weigh yourself after the bathroom and before breakfast.", "Then press the plus button and choose Your weight."});
        WAYS.put("nowine", new String[] {"Have sparkling water with lime instead.", "Make lunch the larger meal of the day."});
        WAYS.put("coffee", new String[] {"Have it with breakfast or before training.", "After that, switch to decaf or herbal tea."});
        WAYS.put("nocoffee", new String[] {"Have decaf, herbal tea or sparkling water instead.", "Feeling flat? Walk outside for 10 minutes."});
        WAYS.put("phoneoff", new String[] {"Turn on Do Not Disturb at that time.", "Charge your phone outside the bedroom.", "Read, stretch or shower in the last half hour."});
        WAYS.put("scroll", new String[] {"Set a daily limit for both apps in your phone's Digital Wellbeing settings.", "Move them off your home screen.", "When you reach for them, stand up and walk for two minutes first."});
        WAYS.put("phone", new String[] {"Put it on your home screen or in your Dock.", "The rest records by itself."});
        WAYS.put("sync", new String[] {"Open Healthbase on your phone with the ring close by.", "Pull down from the top of the page to sync."});
        WAYS.put("fine", new String[] {"Keep the same bedtime tonight.", "Charge your ring and watch while you shower."});
        WAYS.put("closed", new String[] {"If you are hungry, have a small yoghurt, a banana or a glass of milk.", "Water or herbal tea helps if it is only a craving."});
        WAYS.put("bars", new String[] {"Open Train and press Start. The sets are filled in for you.", "Short on time? Do exercises 1 and 2 and leave the rest."});
        WAYS.put("barbell", new String[] {"Open Train and press Start. The sets are filled in for you.", "Short on time? Do exercises 1 and 2 and leave the rest."});
    }
    private static final List<String> EATING = Arrays.asList("breakfast", "closed", "dinner", "fibre", "greens", "lunch", "rice", "snack");

    /** Name of the badge; its picture is the drawable ns_name. */
    public static String badge(String goal) {
        String said = goal.toLowerCase(Locale.US) + " ";
        for (String[] r : RULES) if (said.contains(r[0])) return r[1];
        return "star";
    }

    /** What to do, for a goal that brings no list of its own. */
    public static String[] ways(String goal) {
        String[] w = WAYS.get(badge(goal));
        return w == null ? new String[0] : w;
    }

    public static String heading(String goal) {
        return EATING.contains(badge(goal)) ? "What to eat" : "How to do it";
    }
}
