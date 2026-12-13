from pathlib import Path


def reference_asset(items: Path, name: str) -> Path:
    """Two retired cell sprites remain immutable palette inputs, not runtime items."""
    if name in ("infinity_cell.png", "infinity_fluid_cell.png"):
        return Path(__file__).resolve().parents[1] / "reference" / name
    return items / name


SEED = None  # 纯确定性位图清单（无随机）；字节幂等由手写 PNG 直写保证

# --- 基色（只能来自 infinity_cell / infinity_fluid_cell / miao_coin 三张实图）---
BASE = {
    # 外壳与读法骨架：infinity_cell.png（40/64/36-29-36 三档灰 + 黑空腔）
    "S": (40, 40, 40),      # 壳体主灰
    "H": (64, 64, 64),      # 壳体受光高亮
    "C": (36, 29, 36),      # 壳体背光（冷暗）
    "o": (0, 0, 0),         # 空腔黑 / 通道弧分隔
    # 通道色：两张旧单元与 infinity_cell 中心语汇
    "B": (0, 162, 232),     # 通道·物品蓝（两张旧单元共用同值）
    "P": (197, 21, 201),    # 通道·源质紫（infinity_cell 角标同值）
    "y": (255, 242, 0),     # 家族黄（旧单元中心 8px = 新币体受光）
    # 猫猫币母题：miao_coin.png 币体色阶
    "g": (252, 187, 35),   # 币体金
    "d": (246, 165, 30),   # 币体背光金
    "r": (132, 46, 7),     # 币体厚边（最暗金）
    "e": (111, 37, 2),     # 币面阴刻（猫眼/鼻）
    "w": (254, 254, 192),  # 币面高光乳白
}


def _tint(rgb, t):
    """基色向白线性插值 = 同色相浅调，不产生包外新色相。"""
    return tuple(round(c + (255 - c) * t) for c in rgb)


Q_TINT = 0.60  # 流体青 = 物品蓝向白插值 60%（同色相浅调，与左半蓝弧一眼可分）
DERIVED = {"Q": _tint(BASE["B"], Q_TINT)}  # -> (153, 218, 246)

PALETTE = dict(BASE)
PALETTE.update(DERIVED)

# --- 外壳骨架（逐字取自 infinity_cell.png 的八边形轮廓）---
OCTAGON_SPANS = {
    0: (7, 8), 1: (6, 9), 2: (5, 10), 3: (4, 11), 4: (3, 12), 5: (2, 13),
    6: (1, 14), 7: (1, 14), 8: (1, 14), 9: (1, 14),
    10: (2, 13), 11: (3, 12), 12: (4, 11), 13: (5, 10), 14: (6, 9),
}

# --- 位图清单（唯一美术权威；16x16，'.'=透明）---
ART = [
    ".......HH.......",
    "......HooH......",
    ".....HBooQH.....",
    "....SBooooQS....",
    "...SBooooooQS...",
    "..SBoyyoogdoQS..",
    ".SBooywyggdooQS.",
    ".SBoyeeggeedoQS.",
    ".SBoyeeggeedoQS.",
    ".SBogggeegdroQS.",
    "..SooddrrrrooS..",
    "...CPorrrroPC...",
    "....CPooooPC....",
    ".....CPPPPC.....",
    "......CCCC......",
    "................",
]

CASING = {"S", "H", "C"}                # 环 1 = 壳体三档明度
LINING = {"B", "Q", "P", "o"}           # 环 2 = 三通道弧 + 黑分隔
BADGE = {"g", "y", "w", "d", "r", "e"}  # 空腔 = 猫猫币徽记（金体 + 阴刻）
