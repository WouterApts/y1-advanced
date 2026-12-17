"""Write a demo advanced.xml for the README screenshots, with no personal data.

python3 seed_demo_data.py app/src/main/assets/y1_advanced_drills.json demo-advanced.xml
Back up the app's data on the device first (run-as y1.advanced.app tar), copy the file over shared_prefs/advanced.xml
with the app stopped, and restore the backup when the captures are done. History uses Settings › Developer › Sample
sessions in the debug build.
"""
import json, sys, html
from xml.sax.saxutils import escape
asset = json.load(open(sys.argv[1]))
out = sys.argv[2]
drills = []
for d in asset:
    d = dict(d, id="demo-" + d["id"], updatedAt=1796700000000)
    drills.append(d)
def entries(tid, ids):
    return [{"drillId": "demo-" + i, "id": f"{tid}-{n}", "balls": None} for n, i in enumerate(ids)]
trainings = [
    {"name": "Attacking Play", "id": "demo-attacking", "cover": "art:backhand-man",
     "entries": entries("demo-attacking", ["adv-inside-out", "adv-approach-fh", "adv-approach-bh",
                                           "adv-ambush", "adv-volley-mix", "adv-match-chaos"])},
    {"name": "Backhand Consistency", "id": "demo-backhand", "cover": "art:backhand-woman",
     "entries": entries("demo-backhand", ["adv-touch-switch", "adv-baseline-depth", "adv-inside-out",
                                          "adv-approach-bh", "adv-wrong-foot"])},
]
corner = {"id": "demo-bag-corner", "name": "Angled right", "x": 2.5, "fromBack": 3.0, "angleDeg": -20, "sport": "Padel"}
def step(t, sid, speed, angle, aim, feed=8):
    return {"target": t, "id": sid, "count": 1, "speed": speed, "angle": angle, "interval": 1, "feed": feed, "spin": 0, "aim": aim}
padel_drills = [
    {"name": "Left side or back glass?", "id": "demo-padel-left", "steps": [], "bagPosition": "GLASS", "customBag": corner,
     "shot": None, "graph": {"states": [
        {"members": [step(7, "p1", 8, 30, -5.0)], "x": 100.0, "y": 80.0, "id": "ps1",
         "chances": {"ps1": 30, "ps2": 70}, "badgeNumber": 1},
        {"members": [step(13, "p2", 7, 40, -5.0)], "x": 240.0, "y": 80.0, "id": "ps2",
         "chances": {"ps1": 100}, "badgeNumber": 2}], "startId": "ps1"},
     "tags": ["Backhand", "Low"], "updatedAt": 1796700000000},
    {"name": "Net Volleys", "id": "demo-padel-volleys", "steps": [step(8, "v1", 6, 20, 5.0), step(7, "v2", 6, 20, -5.0)],
     "bagPosition": "PADEL_T", "customBag": None, "shot": None, "graph": None, "tags": ["Volley", "Net"], "updatedAt": 1796700000000},
]
outing = {"trainingId": "training-advanced", "entryId": "training-advanced-0", "drills": [],
          "startedAt": 1796815675774, "updatedAt": 1796815675774}
strings = {
    "drills": json.dumps(drills, ensure_ascii=False), "trainings": json.dumps(trainings), "selected": "training-advanced",
    "outing": json.dumps(outing), "padel.customPositions": json.dumps([corner]), "drillSort": "Type", "welcome": "Done",
    "seenMachines": json.dumps(["NESP-5101", "NESP-5102"]), "sport": "Tennis",
    "padel.drills": json.dumps(padel_drills), "padel.selected": "demo-padel-left",
    "pickleball.selected": "training-pickleball-basics",
}
bools = {"showDynamicGuideOnOpen": False, "stepSwipeHintSeen": True, "collectionTipSeen": True, "sampleSessions": True}
lines = ["<?xml version='1.0' encoding='utf-8' standalone='yes' ?>", "<map>"]
for k, v in strings.items():
    lines.append(f'    <string name="{k}">{escape(v, {chr(34): "&quot;"})}</string>')
for k, v in bools.items():
    lines.append(f'    <boolean name="{k}" value="{str(v).lower()}" />')
lines.append("</map>")
open(out, "w").write("\n".join(lines) + "\n")
