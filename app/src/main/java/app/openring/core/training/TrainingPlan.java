package app.openring.core.training;

/** Made by tools/make_training_plan.py from Healthbase's training.json. Change that file, not this one. */
final class TrainingPlan {
    private TrainingPlan() {}

    /** id, name, exercise shown as its picture, words once it is reached. */
    static final String[][] GOALS = {
        {"planche", "Straddle planche", "straddle", "You held a straddle planche for 5 seconds. Keep building the hold."},
        {"handstand", "Handstand", "handstand", "You held a freestanding handstand for a minute."},
        {"hs2planche", "Handstand to straddle planche", "negstraddle", "You lowered from a handstand to a straddle planche. Keep it slow and level."}
    };

    /** Per goal: exercise id, target (seconds or reps), share of the way in %, line (p planche, h handstand, b both). */
    static final String[][][] STEPS = {
        {{"lean", "30", "2", "p"}, {"frog", "30", "3", "p"}, {"tuck", "15", "15", "p"}, {"advtuck", "12", "25", "p"}, {"oneleg", "8", "20", "p"}, {"straddle", "5", "35", "p"}},
        {{"wallhs", "45", "10", "h"}, {"tuckhs", "30", "10", "h"}, {"handstand", "10", "30", "h"}, {"handstand", "30", "30", "h"}, {"handstand", "60", "20", "h"}},
        {{"handstand", "30", "15", "h"}, {"tuck", "15", "5", "p"}, {"negtuck", "3", "10", "b"}, {"advtuck", "12", "15", "p"}, {"negadv", "3", "15", "b"}, {"straddle", "5", "25", "p"}, {"negstraddle", "3", "15", "b"}}
    };

    /** Per goal: the main sessions, most useful first, with the exercises that help. */
    static final String[][][] FOCUS = {
        {{"b", "pseudo planche push-ups and pike push-ups"}, {"a", "dips and pull-ups"}, {"c", "L-sits and lever raises"}},
        {{"b", "pike push-ups and hollow holds"}, {"c", "L-sits and lever raises"}, {"a", "dips and pull-ups"}},
        {{"b", "pseudo planche push-ups and pike push-ups"}, {"a", "dips and pull-ups"}, {"c", "L-sits and lever raises"}}
    };

    /** Warm-up drills: id, name, amount, video id, second the drill starts, video by, cue, group. */
    static final String[][] DRILLS = {
        {"u-hang", "Relaxed hang", "60 s", "ShkBXOGK7A8", "0", "FitnessFAQs", "Let your shoulders rise towards your ears and breathe slowly to stretch your lats. Split the time if your grip gives out.", "bar"},
        {"w-circles", "Wrist circles", "10 each way", "PLT5Ey6uWWk", "20", "FitnessFAQs", "Clasp your hands and draw big, slow circles.", "hands"},
        {"w-waves", "Wrist waves", "10 waves", "PLT5Ey6uWWk", "35", "FitnessFAQs", "Hands stay clasped. Roll the wave from one wrist to the other.", "hands"},
        {"w-stretch", "Interlocked finger stretch", "20 s", "PLT5Ey6uWWk", "50", "FitnessFAQs", "Lace your fingers and turn the palms away from you.", "hands"},
        {"w-torsion", "Wrist torsion", "10 each side", "PLT5Ey6uWWk", "70", "FitnessFAQs", "Hold the hand and turn the forearm against it.", "hands"},
        {"w-leans", "Wrist leans", "10 reps", "PLT5Ey6uWWk", "95", "FitnessFAQs", "On your knees, palms flat. Lean forward over straight arms, then back.", "floor"},
        {"w-thumbs", "Thumbs forward leans", "10 reps", "PLT5Ey6uWWk", "125", "FitnessFAQs", "Turn the hands out so the thumbs point forward, then lean.", "floor"},
        {"w-turns", "Wrist rotations", "10 each way", "PLT5Ey6uWWk", "155", "FitnessFAQs", "Palms stay flat while the elbows draw circles.", "floor"},
        {"w-sides", "Side to side leans", "10 each side", "PLT5Ey6uWWk", "175", "FitnessFAQs", "Fingers point out. Shift your weight from hand to hand.", "floor"},
        {"w-knuckle", "First knuckle push-up", "10 reps", "PLT5Ey6uWWk", "295", "FitnessFAQs", "Lift the palms and press up onto the first knuckles.", "floor"},
        {"w-pushup", "Wrist push-up", "8 reps", "PLT5Ey6uWWk", "320", "FitnessFAQs", "From fists to the backs of the hands and up. Stay light on them.", "floor"},
        {"u-scappush", "Scapula push-up", "10 reps", "Ryi0xBaWGu4", "135", "FitnessFAQs", "Arms stay straight. Only the shoulder blades move.", "body"},
        {"u-dislocate", "Shoulder pass-through", "15 reps", "Ryi0xBaWGu4", "200", "FitnessFAQs", "Lie face down with a wide grip on a stick or band. Arms stay straight.", "body"},
        {"u-pullapart", "Band pull-apart", "15 reps", "Ryi0xBaWGu4", "235", "FitnessFAQs", "Pull the band to your chest with straight arms.", "body"},
        {"u-tsquat", "Squat with chest turn", "5 each side", "Ryi0xBaWGu4", "250", "FitnessFAQs", "Sit in a deep squat, turn and reach up. Breathe out at the top.", "body"},
        {"u-scappull", "Scapula pull", "5 slow reps", "Ryi0xBaWGu4", "280", "FitnessFAQs", "Hang with straight arms and pull only the shoulder blades down.", "bar"},
        {"u-wallslide", "Wall slide", "8 reps", "Ryi0xBaWGu4", "310", "FitnessFAQs", "Back and arms stay on the wall while you slide up.", "body"},
        {"l-bridge", "Single leg glute bridge", "10 each side", "LFvZ-d4rDac", "30", "Bret Contreras", "Push through the heel and keep the hips level.", "body"}
    };

    /** Places in the gym: id, name. */
    static final String[][] AREAS = {
        {"bar", "Pull-up bar"},
        {"mat", "Yoga mat"},
        {"dips", "Dip bars"},
        {"rings", "Rings or low bar"},
        {"rack", "Squat rack"},
        {"weights", "Free weights"}
    };

    /** Drills done together in one place: id, name, area. */
    static final String[][] GROUPS = {
        {"bar", "Hang and pull", "bar"},
        {"hands", "Wrists, hands free", "mat"},
        {"floor", "Wrists on the floor", "mat"},
        {"body", "Shoulders and hips", "mat"}
    };

    /** Per session: its warm-up drills in order. */
    static final String[][] WARMUP = {
        {"u-hang", "u-scappull", "w-circles", "w-waves", "w-torsion", "w-leans", "w-thumbs", "w-sides", "w-knuckle", "w-pushup", "u-pullapart", "u-scappush", "u-tsquat"},
        {"u-hang", "w-circles", "w-waves", "w-torsion", "w-leans", "w-thumbs", "w-sides", "w-knuckle", "w-pushup", "u-dislocate", "u-wallslide", "u-scappush", "u-tsquat"},
        {"u-hang", "u-scappull", "w-circles", "w-waves", "w-torsion", "w-leans", "w-thumbs", "w-sides", "w-knuckle", "w-pushup", "u-scappush", "l-bridge", "u-tsquat"},
        {"w-circles", "w-leans", "w-thumbs", "w-sides", "w-pushup", "u-scappush"},
        {"w-circles", "w-leans", "w-sides", "w-pushup", "u-scappush", "u-tsquat", "l-bridge"}
    };

    /** id, name, note, the one area for all of it or empty. */
    static final String[][] SESSIONS = {
        {"a", "Bent Arm Strength", "Stronger pulling and dipping, the base under every planche and handstand. About 60 min.", ""},
        {"b", "Shoulder and Leg Strength", "Overhead pushing power for handstands, and strong legs from squats. About 60 min.", ""},
        {"c", "Straight Arm and Core", "Levers, L-sits and hips: the stiff arms and tight body a planche needs. About 60 min.", ""},
        {"short", "15 Minute Skill Practice", "Balance and control for your goal skill, at home on a busy day. About 15 min.", ""},
        {"away", "No Equipment Circuit", "Keeps your strength while you are away from a gym: 3 rounds, about 20 min.", "mat"}
    };

    /** Per session: exercise id (or "skill" for the current step of the goal), sets, lowest, highest. */
    static final String[][][] ITEMS = {
        {{"skill", "0", "0", "0"}, {"dip", "4", "6", "12"}, {"pullup", "4", "5", "10"}, {"legraise", "3", "6", "12"}, {"row", "3", "8", "12"}, {"splitsquat", "3", "8", "12"}},
        {{"skill", "0", "0", "0"}, {"pike", "4", "5", "10"}, {"pseudo", "3", "5", "10"}, {"hollow", "3", "20", "40"}, {"squat", "3", "6", "10"}, {"chinup", "3", "6", "10"}},
        {{"skill", "0", "0", "0"}, {"dip", "3", "6", "12"}, {"lsit", "4", "10", "20"}, {"frontlever", "3", "5", "8"}, {"rdl", "3", "6", "10"}, {"lunge", "3", "10", "12"}},
        {{"scap", "2", "10", "15"}, {"skill", "0", "0", "0"}, {"pseudo", "3", "5", "10"}, {"hollow", "2", "20", "40"}},
        {{"pushup", "3", "10", "20"}, {"lunge", "3", "10", "15"}, {"pike", "3", "6", "12"}, {"bridge", "3", "10", "15"}, {"plank", "3", "30", "60"}}
    };

    /** id, name, hold or reps, "load" when weight can be added, video id, video by, three cues, figure, number of photos, photo by, second the exercise starts in the video. */
    static final String[][] EXERCISES = {
        {"lean", "Planche lean", "hold", "", "kOmW9CJvKv4", "Daniel Hristov", "Lock your elbows and turn them forward.", "Push the floor away so your upper back rounds.", "Lean until your shoulders pass your fingertips, hips level.", "e 5 72 115 72;p 62 72 74 46;p 74 46 44 57 14 69;h 83 43", "1", "FitnessFAQs", "515", "mat"},
        {"frog", "Frog stand", "hold", "", "kdB-UJg3s-Q", "Andry Strong", "Rest your knees on the outside of your elbows.", "Look ahead of your hands, not at your feet.", "Shift forward slowly until your toes float.", "e 5 72 115 72;p 62 72 71 60 64 47;p 64 47 42 40 60 57 42 62;h 74 45", "1", "SaturnoMovement", "12", "mat"},
        {"tuck", "Tuck planche", "hold", "", "3iTGUaMPrHs", "Andry Strong", "Arms straight before your feet leave the floor.", "Hips as high as your shoulders.", "Knees tight to your chest, shoulders ahead of your hands.", "e 5 72 115 72;p 58 72 69 46;p 69 46 56 40 44 44 61 56 43 59;h 78 44", "1", "Andry Strong", "260", "mat"},
        {"advtuck", "Advanced tuck planche", "hold", "", "52kD1wrjYy8", "Andry Strong", "Flatten your back before you open your hips.", "Move your knees away from your chest, thighs pointing down.", "Lean further forward than in the tuck.", "e 5 72 115 72;p 56 72 70 46;p 70 46 40 46 46 62 28 64;h 79 44", "1", "Andry Strong", "210", "mat"},
        {"oneleg", "One leg planche", "hold", "", "Na3Z1yqZxLw", "Tomi Huynh", "Start from a steady advanced tuck.", "Stretch one leg back, level with your hips.", "Swap legs each set and log your weaker side.", "e 5 72 115 72;p 55 72 70 46;p 70 46 40 46 9 46;p 40 46 47 61 30 63;h 79 44", "1", "Daniel Hristov", "41", "mat"},
        {"straddle", "Straddle planche", "hold", "", "YPpPXnlo_G0", "Andry Strong", "Both legs straight and as wide as you can.", "Squeeze your glutes so your hips stay level.", "Keep pushing the floor away for the whole hold.", "e 5 72 115 72;p 53 72 70 46;p 70 46 40 46 9 39;p 40 46 13 54;h 79 44", "1", "Andry Strong", "4", "mat"},
        {"wallhs", "Chest to wall handstand", "hold", "", "QDZz8BAaRQM", "Andry Strong", "Walk your feet up the wall, hands close to it.", "Push the floor away so your shoulders reach your ears.", "Ribs in, legs straight, only your toes touch the wall.", "e 5 72 115 72;e 40 4 40 72;p 60 72 56 48;p 56 48 50 30 43 7;h 63 57", "1", "FitnessFAQs", "0", "mat"},
        {"tuckhs", "Wall tuck handstand", "hold", "", "7A76c-S7gxE", "FitnessFAQs", "From chest to wall, bend your knees and slide your feet down.", "Hips over your shoulders, arms straight.", "Take one foot, then both, off the wall and balance with your fingers.", "e 5 72 115 72;e 40 4 40 72;p 66 72 63 48;p 63 48 62 26 48 38 43 20;h 70 57", "1", "FitnessFAQs", "395", "mat"},
        {"handstand", "Freestanding handstand", "hold", "", "xhUn3b04ALI", "Andry Strong", "Learn to step out safely before you try to balance.", "Falling over: press your fingers down. Falling back: push through your palms.", "Arms by your ears, squeeze your legs together.", "e 5 72 115 72;p 60 72 60 48;p 60 48 60 28 60 6;h 66 57", "1", "Andry Strong", "510", "mat"},
        {"negtuck", "Lower to tuck planche", "reps", "", "DTjB4VAjXUg", "Why Not Josh", "Start in a handstand, then tuck your knees.", "Lean your shoulders forward as your hips come down, arms locked.", "Take 3 to 5 seconds and stop in the tuck planche.", "e 5 72 115 72;g 58 72 58 48 58 6;j 64 57;p 58 72 69 46;p 69 46 56 40 44 44 61 56 43 59;h 78 44", "2", "Andry Strong", "0", "mat"},
        {"negadv", "Lower to advanced tuck", "reps", "", "bWOP39nXtbA", "Daniel Hristov", "Same path as the tuck, with your back flat.", "Your shoulders travel forward before your hips drop.", "Stop level for a second before you come down.", "e 5 72 115 72;g 58 72 58 48 58 6;j 64 57;p 56 72 70 46;p 70 46 40 46 46 62 28 64;h 79 44", "2", "Andry Strong", "12", "mat"},
        {"negstraddle", "Handstand to straddle planche", "reps", "", "81nA7xl7BaY", "Andry Strong", "Open your legs wide in the handstand first.", "Lower as one piece: shoulders forward, hips and legs level.", "Hold the straddle planche for a second at the bottom.", "e 5 72 115 72;g 58 72 58 48 58 6;j 64 57;p 53 72 70 46;p 70 46 40 46 9 39;p 40 46 13 54;h 79 44", "2", "Andry Strong, FitnessFAQs", "340", "mat"},
        {"scap", "Scapula push-up", "reps", "", "Ng-iiDUd_fs", "SaturnoMovement", "Hold a push-up position with straight arms, or rest on your forearms to start.", "Let your shoulder blades meet, then push them apart.", "Only your shoulder blades move.", "e 5 72 115 72;p 80 72 80 44;p 80 44 48 56 14 69;h 90 41;g 80 50 48 59 14 69", "1", "SaturnoMovement", "21", "mat"},
        {"pseudo", "Pseudo planche push-up", "reps", "", "odcPqBOlJhI", "FitnessFAQs", "Hands beside your ribs, fingers turned out a little.", "Keep the forward lean on the way down and up.", "A few clean reps beat many poor ones. Lean further to make it harder.", "e 5 72 115 72;p 60 72 54 62 74 62;p 74 62 44 66 14 70;h 84 60;g 60 72 74 47 44 58 14 69;j 84 44", "2", "FitnessFAQs", "11", "mat"},
        {"pike", "Pike push-up", "reps", "", "Yy6Bs3woWTY", "FitnessFAQs", "Hips high, feet on the floor or on a box.", "Lower your head in front of your hands.", "Press back up and away from the floor.", "e 5 72 115 72;p 78 72 90 60 76 54;p 76 54 48 26 26 70;h 84 64;g 78 72 70 44 48 26;j 74 54", "1", "SaturnoMovement", "31", "mat"},
        {"pushup", "Push-up", "reps", "", "ck1X4o0B5nM", "SaturnoMovement", "One straight line from head to heels.", "Lower until your chest is just above the floor.", "Take three seconds down to make it harder.", "e 5 72 115 72;p 78 72 66 60 80 61;p 80 61 46 66 14 70;h 90 58;g 78 72 80 46 46 58 14 69;j 90 42", "2", "free-exercise-db", "26", "mat"},
        {"pullup", "Pull-up", "reps", "load", "rmdn5X_KLkY", "SaturnoMovement", "Start from a full hang, palms facing away.", "Pull your shoulders down first, then your elbows.", "Chin over the bar without swinging.", "e 30 10 90 10;p 60 10 74 24 62 24;p 62 24 60 48 58 74;h 62 7;g 60 10 60 34 60 58;j 68 26", "2", "free-exercise-db", "38", "bar"},
        {"chinup", "Chin-up", "reps", "load", "Oi3bW9nQmGI", "SaturnoMovement", "Palms facing you, hands shoulder width.", "Lead with your chest, elbows to your ribs.", "Lower all the way to straight arms.", "e 30 10 90 10;p 60 10 72 28 60 24;p 60 24 58 48 66 72;h 60 6;g 60 10 60 34 60 58;j 68 26", "2", "free-exercise-db", "0", "bar"},
        {"dip", "Dip", "reps", "load", "CrbIq-T-h8I", "SaturnoMovement", "Start with locked arms, shoulders pushed down.", "Lean forward a little and lower to a right angle.", "Stop higher if the front of your shoulder hurts.", "e 34 44 86 44;e 38 44 38 76;e 82 44 82 76;p 60 44 46 34 62 30;p 62 30 58 54 44 70;h 70 22;g 60 44 60 18;j 64 9", "2", "free-exercise-db", "3", "dips"},
        {"row", "Feet raised row", "reps", "", "751z3UV_0yQ", "SaturnoMovement", "Hang under a bar or rings, body straight.", "Pull your chest to the bar.", "Keep your hips up on the way down.", "e 74 14 98 14;e 6 50 26 50;e 10 50 10 72;p 86 14 76 28 88 32;p 88 32 52 40 16 48;h 97 27;g 86 14 88 48 52 50 16 48", "2", "free-exercise-db", "90", "rings"},
        {"frontlever", "Tuck front lever raise", "reps", "", "AGhb8V8M758", "FitnessFAQs", "Hang with your knees tucked.", "Push the bar down with straight arms until your back is level.", "Lower slowly to the hang.", "e 40 10 100 10;p 70 10 76 40;p 76 40 46 42 60 24 44 26;h 86 38;g 70 10 70 36 68 60;j 77 28", "1", "Andry Strong", "125", "bar"},
        {"legraise", "Hanging leg raise", "reps", "", "QyVq5oUBpss", "FitnessFAQs", "Hang still, shoulders pulled down.", "Lift straight legs level with your hips or higher.", "Lower slowly so you do not swing.", "e 30 8 90 8;p 54 8 54 30 52 52 86 48;h 61 24;g 52 52 52 78", "2", "SaturnoMovement", "110", "bar"},
        {"lsit", "L-sit", "hold", "", "cu0fHp8HCDo", "FitnessFAQs", "Hands beside your hips, elbows locked.", "Push your shoulders down and lift your hips.", "Legs straight; bend one knee to make it easier.", "e 5 72 115 72;e 36 66 54 66;p 45 66 45 32;p 45 32 43 58 88 56;h 46 22", "1", "SaturnoMovement", "160", "dips"},
        {"hollow", "Hollow body hold", "hold", "", "uZqTUwq96iU", "FitnessFAQs", "Press your lower back into the floor.", "Lift your shoulders and straight legs.", "Raise your legs higher if your back lifts.", "e 5 72 115 72;p 98 56 78 62;p 78 62 56 69 44 69 12 58;h 86 57", "1", "SaturnoMovement", "195", "mat"},
        {"plank", "Plank", "hold", "", "Tp7jFLRmXu8", "FitnessFAQs", "Elbows under your shoulders, forearms on the floor.", "Push the floor away, squeeze glutes and stomach.", "Do not let your hips sag.", "e 5 72 115 72;p 94 71 80 71 80 54;p 80 54 48 61 14 70;h 90 49", "1", "SaturnoMovement", "62", "mat"},
        {"squat", "Back squat", "reps", "load", "_vNjV8teHW0", "Born Fitness", "Bar on your upper back, feet shoulder width.", "Sit down between your knees, chest up.", "Drive the floor away through your whole foot.", "e 5 74 115 74;e 50 26 74 26;p 60 26 44 50 68 52 58 73 67 73;h 67 17;g 58 73 58 12", "2", "free-exercise-db", "4", "rack"},
        {"rdl", "Romanian deadlift", "reps", "load", "u87dwyD3EL0", "Physio Plus Fitness", "Soft knees, push your hips back.", "Slide the bar down your thighs with a flat back.", "Stop when your hamstrings are tight, then stand.", "e 5 74 115 74;e 64 56 80 56;p 76 32 44 36 54 54 50 73 60 73;p 76 32 72 56;h 86 29;g 50 73 52 42 52 14", "2", "free-exercise-db", "0", "weights"},
        {"splitsquat", "Bulgarian split squat", "reps", "load", "q4iZhYpVOOA", "FitnessFAQs", "Back foot on a bench, front foot well ahead.", "Drop straight down, front knee over your foot.", "Log one side; do the same on the other.", "e 5 74 115 74;e 14 54 38 54;e 18 54 18 74;p 60 18 58 46 80 52 78 73 88 73;p 58 46 48 68 28 53;h 61 8", "2", "FitnessFAQs, free-exercise-db", "38", "weights"},
        {"lunge", "Reverse lunge", "reps", "load", "1LuRcKJMn8w", "FitnessFAQs", "Step back and lower your back knee.", "Keep your front heel on the floor.", "Log one side; do the same on the other.", "e 5 74 115 74;p 60 18 58 46 80 50 78 73 88 73;p 58 46 48 70 28 66;h 61 8", "2", "free-exercise-db", "194", "weights"},
        {"bridge", "Single leg glute bridge", "reps", "", "LFvZ-d4rDac", "FitnessFAQs", "Lie on your back, one foot flat on the floor.", "Push through your heel until your hip is straight.", "Pause at the top without arching your back.", "e 5 72 115 72;p 92 69 58 54 38 48 38 71;p 58 54 26 32;h 101 67;g 92 69 58 69 38 48", "2", "free-exercise-db", "30", "mat"}
    };
}
