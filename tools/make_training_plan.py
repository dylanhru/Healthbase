#!/usr/bin/env python3
"""Writes TrainingPlan.java from Healthbase's training.json, so both apps show the same plan.

Usage: python3 tools/make_training_plan.py path/to/training.json
"""
import json
import sys
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "app/src/main/java/app/openring/core/training/TrainingPlan.java"


def q(v):
    return json.dumps(str(v))  # ASCII with \\uXXXX escapes, which Java reads the same way


def row(values):
    return "{" + ", ".join(q(v) for v in values) + "}"


p = json.loads(Path(sys.argv[1]).read_text(encoding="utf-8"))
ex = ",\n".join("        " + row([x["id"], x["name"], x["kind"], "load" if x.get("load") else "", x["video"], x["by"], *(x["cues"] or ["", "", ""]), x["fig"], x["photos"], x["photo_by"], x["start"], x["area"]]) for x in p["exercises"])
ses = ",\n".join("        " + row([s["id"], s["name"], s["note"], s.get("area", ""), "main" if s.get("main") else ""]) for s in p["sessions"])
items = ",\n".join("        {" + ", ".join(row(i) for i in s["items"]) + "}" for s in p["sessions"])
goals = ",\n".join("        " + row([g["id"], g["name"], g["photo"], g["done"], g.get("light", "short")]) for g in p["goals"])
steps = ",\n".join("        {" + ", ".join(row([s["id"], s["target"], s["weight"], s["line"]]) for s in g["steps"]) + "}" for g in p["goals"])
focus = ",\n".join("        {" + ", ".join(row(f) for f in g["focus"]) + "}" for g in p["goals"])
drills = ",\n".join("        " + row([d["id"], d["name"], d["amount"], d["video"], d["start"], d["by"], d["cue"], d["group"], d.get("fig", "")]) for d in p["drills"])
groups = ",\n".join("        " + row([g["id"], g["name"], g["area"]]) for g in p["warmup_groups"])
areas = ",\n".join("        " + row([a["id"], a["name"]]) for a in p["areas"])
ladders = ",\n".join("        " + row(l) for l in p["ladders"])
warm = ",\n".join("        " + row(s["warmup"]) for s in p["sessions"])
OUT.write_text(f'''package app.openring.core.training;

/** Made by tools/make_training_plan.py from Healthbase's training.json. Change that file, not this one. */
final class TrainingPlan {{
    private TrainingPlan() {{}}

    /** id, name, exercise shown as its picture, words once it is reached, session for a light day. */
    static final String[][] GOALS = {{
{goals}
    }};

    /** Per goal: exercise id, target (seconds or reps), share of the way in %, line (Training.covers says which lines a line proves). */
    static final String[][][] STEPS = {{
{steps}
    }};

    /** Per goal: the main sessions, most useful first, with the exercises that help. */
    static final String[][][] FOCUS = {{
{focus}
    }};

    /** Warm-up drills: id, name, amount, video id, second the drill starts, video by, cue, group, drawing or empty. */
    static final String[][] DRILLS = {{
{drills}
    }};

    /** Places in the gym: id, name. */
    static final String[][] AREAS = {{
{areas}
    }};

    /** Drills done together in one place: id, name, area. */
    static final String[][] GROUPS = {{
{groups}
    }};

    /** Versions of one movement, easier first. */
    static final String[][] LADDERS = {{
{ladders}
    }};

    /** Per session: its warm-up drills in order. */
    static final String[][] WARMUP = {{
{warm}
    }};

    /** id, name, note, the one area for all of it or empty, "main" for a hard session. */
    static final String[][] SESSIONS = {{
{ses}
    }};

    /** Per session: exercise id (or "skill" for the current step of the goal), sets, lowest, highest. */
    static final String[][][] ITEMS = {{
{items}
    }};

    /** id, name, hold, reps, min or done, "load" when weight can be added, video id, video by, three cues (or empty), figure, number of photos, photo by (empty: only a drawing), second the exercise starts in the video. */
    static final String[][] EXERCISES = {{
{ex}
    }};
}}
''', encoding="utf-8")
print("wrote", OUT)
