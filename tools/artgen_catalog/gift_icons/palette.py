"""Gift wrap palettes. Only the original 32 designs have review board cells."""

from dataclasses import dataclass
from pathlib import Path

from .enamel import tint


@dataclass(frozen=True)
class Wrap:
    cell: int | None
    paper: str
    lid: str
    top: str
    ribbon: str
    # Local centre offset and scale of the relief on the front panel.
    mount: tuple[float, float, float] = (0, 0, 1)


# Use GiftIconCatalog order here. Only the cell numbers refer to the original
# 8 x 4 review board. Later registry additions must not shift existing identities.
WRAPS = {
    "starter": Wrap(1, "ad774a", "b68150", "d09965", "moss", (0.36, 0.29, 1)),
    "steam": Wrap(2, "b44728", "bc4e2c", "df7346", "cream", (0.36, 0.82, 0.98)),
    "lv": Wrap(3, "5b5a61", "626267", "8b898b", "gold", (0, 0.28, 1)),
    "mv": Wrap(4, "c27406", "cf7c07", "f7a72a", "cream"),
    "hv": Wrap(5, "fd4800", "f84b00", "ff7e24", "cream"),
    "ev": Wrap(6, "741bb8", "7b1dbe", "a546e3", "lilac"),
    "iv": Wrap(7, "1038ae", "143cad", "265de5", "sky"),
    "luv": Wrap(8, "008895", "028e99", "17c8c6", "cream"),
    "festival": Wrap(27, "cb0811", "dc0814", "f22826", "gold"),
    "mail": Wrap(21, "e0c3a8", "e8c9ae", "efdec0", "cherry", (-0.2, 0.91, 0.97)),
    "team": Wrap(25, "0055bc", "005fc9", "1285fa", "frost"),
    "energy": Wrap(10, "00828c", "038896", "1bb7b9", "lemon", (0.36, 0.82, 0.98)),
    "ae": Wrap(9, "322f30", "39363b", "514c57", "purple"),
    "decor": Wrap(16, "bdaea4", "c6b6aa", "e4d8c8", "denim"),
    "mining": Wrap(12, "373337", "3e3939", "5b524d", "copper", (-0.21, 0.61, 0.97)),
    "farming": Wrap(13, "e1ad47", "ebbb4d", "ffda7a", "olive", (0.67, 0.19, 1)),
    "food": Wrap(14, "eaceb5", "f2d8bd", "fff0d8", "cherry", (0.36, 0.66, 0.98)),
    "tools": Wrap(11, "794426", "804b2c", "a36f49", "silver", (0.78, 0.84, 0.98)),
    "building": Wrap(15, "ac3024", "ba3827", "e46146", "cream"),
    "magic": Wrap(17, "722083", "792788", "9934a7", "gold", (0.65, 0.5, 1.03)),
    "space": Wrap(20, "20285a", "2b3467", "505886", "silverblue", (0.36, 0.82, 0.98)),
    "ocean": Wrap(19, "005cc3", "0065ce", "158ae9", "cream", (0.36, 0.66, 0.98)),
    "forest": Wrap(18, "1b4f20", "215a23", "448530", "leaf"),
    "winter": Wrap(32, "53a4ef", "5cabed", "8ecbff", "snow"),
    "spring": Wrap(29, "668d40", "719744", "99c16a", "rose", (0.65, 0.5, 1.03)),
    "summer": Wrap(30, "0299a2", "0aa7b3", "34d8d6", "lemon"),
    "autumn": Wrap(31, "f24705", "f45608", "ff791b", "pumpkin"),
    "birthday": Wrap(28, "c575de", "d280e5", "f0a6ff", "cream", (-0.2, 1.04, 0.97)),
    "lottery": Wrap(23, "631387", "721995", "963ad5", "gold", (-0.35, -0.43, 1.04)),
    "achievement": Wrap(24, "ffb006", "ffb609", "ffcc25", "cherry"),
    "admin": Wrap(26, "423f3d", "4c4845", "796f64", "gold", (-0.2, 1.04, 0.97)),
    "trade": Wrap(22, "c3750f", "ce7910", "f5a036", "caramel"),
    # GTValues.TIER_COLORS, with a different ribbon for the bold high tiers.
    "zpm": Wrap(None, "038eab", "0ba7c4", "60e8ef", "snow"),
    "uv": Wrap(None, "056338", "0b7941", "28b466", "gold"),
    "uhv": Wrap(None, "8d1521", "a81a21", "d83432", "silver"),
    "uev": Wrap(None, "5f0e8a", "77129e", "a744df", "rose"),
    "uiv": Wrap(None, "14257b", "1b358b", "355ac6", "gold"),
    "umv": Wrap(None, "e33c46", "f04851", "ff7981", "snow"),
    "uxv": Wrap(None, "630b1b", "761224", "ab1b29", "gold"),
}

RIBBONS = {
    "moss": "526124 6a732c 576528 8fa246 31401a",
    "cream": "e6bf96 f6cfaa eecaa4 fff5dc 8d5539",
    "gold": "e6a42c f6b531 dd9016 ffdb69 9b5209",
    "lilac": "bd8cf4 d0a1ff c49bf6 e7c7ff 682ba4",
    "sky": "008ce6 01a2f7 0084ce 36dcff 003493",
    "frost": "8abaf0 91bce4 89bbf8 daefff 315894",
    "purple": "6d2cac 7423c1 6730ae a55bdd 49166c",
    "denim": "2f5bb3 3c5eb1 3861b4 7292f4 263b7f",
    "copper": "ae5927 c7743d b65f31 ff9e5b 743318",
    "olive": "627624 6b822b 747d20 aead35 434c14",
    "silver": "bbb9be cabfc0 d5cfcd f7ffff 686b7e",
    "silverblue": "aeb8e2 c1c6ea adb1dc e9eeff 62699a",
    "leaf": "4a9430 65ae36 559e36 91d542 234f1e",
    "snow": "e0eeff e2f0ff dcecff ffffff 79a4cf",
    "rose": "eba5b3 f3a3b5 eca5b7 ffdfea a65a67",
    "lemon": "e5bd0c edc725 fbd125 ffe465 b17107",
    "pumpkin": "af2b04 b62b05 bd310a ee5011 7b1f04",
    "caramel": "763f0c 97510e 914a0a c56b1a 562d0a",
}


def fabric(name):
    if name == "cherry":
        return "ca171a f11a20 c9131a d2181e ca1216 c21518 aa0d11 bb151a 7f1216 830c0c c01714 f33828 cc2218".split()
    band, side, satin, light, dark = RIBBONS[name].split()
    return (
        band,
        side,
        band,
        tint(band, 1.03),
        band,
        tint(band, 1.02),
        tint(satin, 0.92),
        satin,
        dark,
        dark,
        band,
        light,
        tint(light, 0.95),
    )


def labels(root: Path, locale: str) -> dict[str, str]:
    lines = (
        (root / f"src/main/resources/assets/gtit/lang/{locale}.lang").read_text(encoding="utf-8").splitlines()
    )
    prefix = "gtit.gift.icon."
    return {
        key[len(prefix) :]: text
        for line in lines
        if line.startswith(prefix)
        for key, text in [line.split("=", 1)]
    }
