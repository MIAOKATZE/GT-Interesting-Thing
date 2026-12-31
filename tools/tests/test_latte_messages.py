"""Player-facing handbook and reply coverage without loading Minecraft or a private media pack."""
from collections import Counter
from pathlib import Path
import re
import unittest

SRC = Path(__file__).resolve().parents[2] / "src/main"
JAVA = SRC / "java/com/miaokatze/gtit/latte"
LANG = SRC / "resources/assets/gtit/lang"
PREFIX = "gtit.latte."


def required_messages():
    channel = (JAVA / "LatteChannel.java").read_text("utf-8")
    topics = channel.split("public enum Topic {", 1)[1].split("}", 1)[0]
    for topic in re.findall(r"\b[A-Z_]+\b", topics):
        if topic != "NONE":
            for index in range(3):
                yield f"line.after.{topic.lower()}.{index}"
    cafe = (JAVA / "LatteCafe.java").read_text("utf-8")
    for item in re.findall(r"([A-Z]+)\(GTITItemList\.Latte\w+, [1-9]\d*\)", cafe):
        yield "line.taste." + item.lower()
    for food in ("fish", "fruit", "crumb", "soup", "roast", "garden"):
        yield "line.taste." + food
    for item in (
        "flower", "feather", "thread", "bell", "aroma", "sparkle", "reading", "outing",
        "ticking", "rod", "ball", "circuit",
    ):
        for index in range(3):
            yield f"line.{item}.{index}"
    for moment in (1, 2, 4, 8, 16, 32, 64, 128, 256, 512):
        yield f"book.moment.{moment}"
    for page in range(28):
        for row in range(2):
            yield f"book.album.{page}.{row}"
    for stage in range(3):
        for n in range(8):
            yield f"line.talk.{stage}.{n}"
        for side in ("near", "away"):
            yield f"line.worry.{side}.{stage}"
        yield f"line.pet.close.{stage}"
        for n in (1, 2):
            yield f"line.pet.purr.{stage}.{n}"
    for side in ("near", "away"):
        yield f"line.worry.{side}.fright"
        yield f"line.worry.{side}.check"
        for index in range(4):
            yield f"line.talk.{side}.{index}"
    for state in ("touch", "chat", "share", "unsafe", "play", "far", "busy", "full", "space", "pat", "stow", "open", "hide"):
        yield f"cursor.{state}"
    yield "offline"
    yield "respond"
    yield "book.tab.8"
    for key in ("info", "owner", "online", "offline", "form", "state", "fighting", "follow", "readonly"):
        yield "book.visit." + key
    yield "book.hint.mount"
    yield "book.mount.drag"
    yield "book.cursor.adjust"
    yield "book.mount.adjust"
    for key in ("gui", "mui", "hud", "mountedOnly", "keyboard", "area"):
        yield "cursor." + key
        yield "cursor.hint." + key
    for scope in ("portraitHud", "portraitGui", "portraitMotion", "invitations"):
        yield "book." + scope
        yield "book.hint." + scope
    for option in ("portraitSize", "portraitHideSeconds"):
        yield "book.hint." + option
    for cue in ("welcome", "sated", "follow", "stay", "coffee", "feed", "wave", "grow", "rescue", "appearance"):
        yield f"line.{cue}"
    for src in (
        "LatteHandbookPanel.java", "LatteJournalPage.java", "LatteFormPages.java",
        "LatteGearPage.java", "LatteMealTray.java", "LatteControls.java", "LatteMountPage.java",
    ):
        text = (JAVA / src).read_text("utf-8")
        for key in re.findall(r'(?<![\w.])tr\("([a-zA-Z0-9_.]+)"\s*[),]', text):
            yield "book." + key


class LatteMessageTests(unittest.TestCase):
    def test_languages_share_keys_replacements_and_reply_limits(self):
        reference = None
        required = set(required_messages())
        for lang, limit in (("zh_CN", 12), ("en_US", 24)):
            lines = (LANG / (lang + ".lang")).read_text("utf-8").splitlines()
            pairs = [line[len(PREFIX):].split("=", 1) for line in lines if line.startswith(PREFIX)]
            duplicates = [key for key, n in Counter(k for k, v in pairs).items() if n > 1]
            self.assertEqual([], duplicates, lang)
            self.assertEqual(set(), required - dict(pairs).keys(), lang)
            localized = dict(pairs)
            for key in ("book.mount.respond", "book.hint.offer", "cursor.open"):
                self.assertIn("CUSTOM_KEY", localized[key] % "CUSTOM_KEY", (lang, key))
            for key in ("book.mount.size", "book.mount.hide", "cursor.hide"):
                formatted = localized[key] % (125 if key.endswith(".size") else 60)
                self.assertLessEqual(len(formatted), limit, (lang, key))
                self.assertIn("125%" if key.endswith(".size") else "60", formatted, (lang, key))
            for side in ("near", "away"):
                replies = [localized[f"line.worry.{side}.{n}"] for n in (0, 1, 2, "fright", "check")]
                self.assertEqual(len(replies), len(set(replies)), (lang, side))
            shape = {}
            for key, value in pairs:
                self.assertTrue(value.strip(), (lang, key))
                shape[key] = re.findall(r"%[ds]", value)
                if re.fullmatch(r"book\.album\.\d+\.[01]", key):
                    self.assertNotIn("|", value)
                    self.assertLessEqual(len(value), limit, (lang, key))
                if key.startswith("line."):
                    rows = value.split("|")
                    self.assertLessEqual(len(rows), 2, (lang, key))
                    for row in rows:
                        self.assertTrue(row.strip(), (lang, key))
                        self.assertLessEqual(len(row), limit, (lang, key))
            if reference is not None:
                self.assertEqual(reference, shape)
            reference = shape
