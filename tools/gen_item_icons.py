"""把 6 款板子 + 滑雪杖的**物品图标换成真 3D 模型**（不再用 16x16 平面图）。

思路：物品模型（`assets/<ns>/models/item/*.json`）与方块模型同一套格式——
用 `elements` 直接放几何体，贴图沿用**脚上那套 128x32 实体贴图**（UV 同一份像素区，不用另画图）。

两处关键换算：
1. **UV 是 0..16 的名义坐标**（`FaceBakery` 里 `uvs.minU()/16.0F`），不是像素 —— 128 宽贴图：
   `u_json = 像素 / 8`；32 高：`v_json = 像素 / 2`。
2. **每个面的 uv 矩形按方块模型的约定贴**（`FaceBakery.defaultFaceUV`）：
   UP u→+x v→+z；DOWN u→+x v→−z；NORTH u→−x v→−y；SOUTH u→+x v→−y；WEST u→+z v→−y；EAST u→−z v→−y。
   实体模型的自动布局 UV 已知（见 `gen_assets.py` 注释与 mcrender 模板），
   所以按「顶点 → 贴图值」把实体那套 UV 搬到方块空间，方向不会错。

另外：**模型的 GUI 窗口只有一格（16x16x16）**，超出就裁掉 —— 所以图标几何体要缩到 0..16 里，
居中在 (8,8,8)；这比调 `display.gui` 的 translation/scale 可靠（原先的滑雪杖就是这么做的）。

**同款式的 6 份元素几何完全一样，只差 2 行贴图引用 —— 所以每个板种只写两个基模型**
（`<id>_base_gui.json` / `<id>_base_hand.json`，含 `display` + `textures` + 完整 `elements`），
6 款式 × GUI/手持共 12 个文件缩成 `{"parent": "<基模型>", "textures": {...}}` 的小文件（模型继承，
`textures` 子覆盖父）。改几何 = 只改基模型；加一款 = 只加一个几行的小文件。

用法: python gen_item_icons.py   （默认写入仓库；--dry 只渲染预览不落盘）
"""
import json
import math
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))   # 仓库根（本脚本在 tools/ 下）


def _src_main(root):
    """源码集根：单 loader 布局是 src/main，26.2 起这个仓库是多 loader（shared/main + fabric/ + neoforge/）。"""
    for rel in (os.path.join("src", "main"), os.path.join("shared", "main")):
        if os.path.isdir(os.path.join(root, rel)):
            return os.path.join(root, rel)
    return os.path.join(root, "src", "main")


RES = os.path.join(_src_main(ROOT), "resources", "assets", "skis")
MODELS = os.path.join(RES, "models", "item")

ENTITIES = os.path.join(RES, "textures", "entity")
TEX_W, TEX_H = 128, 32          # 脚上贴图尺寸
TEX_PER_UNIT_U = TEX_W / 16.0   # u：1 名义单位 = 8 像素
TEX_PER_UNIT_V = TEX_H / 16.0   # v：1 名义单位 = 2 像素

VARIANTS = ["wood", "graphite", "topo", "brushed", "neon", "leopard"]
BASE = "wood"

# 图标的显示变换（GUI 里那一眼的角度）—— 只旋转不缩放，缩放交给几何体自己
# ⚠ 旋转顺序 = 先 Z 再 Y 后 X（见 rot_vec；实机三轮才试对）：
#   rx=-90 + rz=170：花纹面朝镜头、上下与首版一致；rx 翻号会露出底面，rz 差 180° 上下会颠倒。
GUI_DISPLAY = {
    "modern_ski": {"rotation": [-90, 20, 170], "translation": [0, 0, 0], "scale": [1, 1, 1]},
    "snowboard": {"rotation": [-90, 20, 170], "translation": [0, 0, 0], "scale": [1, 1, 1]},
}

# 手上/地面用 display（*_hand.json 专用）。
# 姿态（用户 2026-10-12 定案）：
#   - 1 人称：竖持 A [90,0,0]（板面朝外、板竖起来），pos/scale 照滑雪杖手上那套换算（实机验证过）。
#   - 3 人称：**现实里的夹板拿法** —— 板竖着夹在**手臂内侧与身体之间**：
#     rotation [90,0,±90] 把板面转到侧向（右 [90,0,-90]、左手镜像 [90,0,90] —— 正反面按用户实机反馈翻转过一次，
#     translation x=-2 朝手臂内侧收（实测 +2 会落到手臂外侧 → 取反；左手由 applyLeftHandFix
#     自动镜像，同一个 json 值两侧语义对称 → 两侧都在内侧）、
#     y=+1 把板心从手位抬到胸口/腋下（8×0.85+1 ≈ 比手高 0.5 m）、z=0.5 收回体前平面。
#     依据：原版左右手 json 平移值相同、靠引擎镜像 translation.x（Forge 补丁参数 applyLeftHandFix），
#     所以 x=侧向(引擎镜像)、y=上、z=前；旋转按原版惯例在 json 里手动镜像 ry/rz。
HAND_DISPLAY = {
    "thirdperson_righthand": {"rotation": [90, 0, -90], "translation": [-2, 1, 0.5], "scale": [0.85, 0.85, 0.85]},
    "thirdperson_lefthand": {"rotation": [90, 0, 90], "translation": [-2, 1, 0.5], "scale": [0.85, 0.85, 0.85]},
    "firstperson_righthand": {"rotation": [90, 0, 0], "translation": [1.13, -4, 1.13], "scale": [0.75, 0.75, 0.75]},
    "firstperson_lefthand": {"rotation": [90, 0, 0], "translation": [1.13, -4, 1.13], "scale": [0.75, 0.75, 0.75]},
}

# 图标里要不要带雪鞋：不带 = 只看板子（小尺寸下更清楚，与原来的 2D 图标观感一致）；
# 带 = 连两只雪鞋一起，更像脚上那一套。
WITH_BOOTS = False


# ----------------------------------------------------------------- 实体空间几何
# (texOffs_u, texOffs_v, mnx, mny, mnz, dx, dy, dz, [绕 y 的角度])
def ski_boxes(side):
    """双板：单侧 = 雪鞋 + 板身 + 板头。side = +1 / -1 决定横向位置。"""
    x = 2.8 * side
    return [
        (0, 0, x - 2.0, 18.0, -2.05, 4, 6, 4, 0.0),     # 雪鞋（z 0.05 躲共面）
        (20, 0, x - 1.5, 23.0, -12.0, 3, 1, 24, 0.0),   # 板身
        (20, 26, x - 1.5, 22.3, -14.0, 3, 1, 2, 0.0),   # 板头上翘
    ]


def snowboard_boxes(side):
    """单板：板组绕 y 转 90°（横在脚下），鞋在板组外、与腿同坐标。"""
    if side == 0:
        yaw = 90.0
        return [
            (20, 0, -2.88, 23.0, -11.0, 5.76, 1, 22, yaw),   # 板身（宽 5.76 = 36 cm）
            (90, 0, -2.88, 22.3, -13.0, 5.76, 1, 2, yaw),    # 板头
            (90, 4, -2.88, 22.3, 11.0, 5.76, 1, 2, yaw),     # 板尾
        ]
    x = 2.8 * side
    return [(0, 0, x - 2.0, 18.0, -2.05, 4, 6, 4, 0.0)]  # 雪鞋


def rot_y(box, deg):
    """绕 y 轴转 deg（ModelPart 的右手 Y 旋转：(x,z) → (x cosθ + z sinθ, −x sinθ + z cosθ)）。
    90° 的整数倍会保持轴对齐；这里只支持 90 的倍数。"""
    quarter = int(round(deg / 90.0)) % 4
    u, v, mnx, mny, mnz, dx, dy, dz, _ = box
    for _ in range(quarter):
        # 四个水平角点映射后取包围盒
        pts = [(mnx, mnz), (mnx + dx, mnz), (mnx + dx, mnz + dz), (mnx, mnz + dz)]
        rp = [(p[1], -p[0]) for p in pts]
        xs = [p[0] for p in rp]
        zs = [p[1] for p in rp]
        mnx, mnz, dx, dz = min(xs), min(zs), max(xs) - min(xs), max(zs) - min(zs)
    return (u, v, mnx, mny, mnz, dx, dy, dz, 0.0)


def collect(board):
    """返回该板的盒子列表（已应用组旋转，实体空间；按 WITH_BOOTS 决定要不要鞋）。"""
    out = []
    if board == "modern_ski":
        for side in (1, -1):
            out += ski_boxes(side)
    else:
        out += snowboard_boxes(0)
        for side in (1, -1):
            out += snowboard_boxes(side)
    if not WITH_BOOTS:
        out = [b for b in out if not (b[5] == 4 and b[6] == 6 and b[7] == 4)]
    return out


# ----------------------------------------------------------------- UV 映射
def entity_uv_faces(box):
    """实体模型自动布局：6 个面各自的「像素 UV 关于实体坐标」的线性函数。

    返回 {方块面名: (u(函数), v(函数))}，函数参数是实体坐标 (ex, ey, ez)。
    系数来自 ModelPart.Cube 的布局（min-y 面 u1..u2 等），斜率恒为 1 像素/单位。
    """
    u, v, mnx, mny, mnz, dx, dy, dz, _ = box
    u0, u1, u2 = u, u + dz, u + dz + dx
    u22, u3, u4 = u + 2 * dx + dz, u + dz + dx + dz, u + 2 * dz + 2 * dx
    v0, v1, v2 = v, v + dz, v + dz + dy
    return {
        # 方块空间 UP ← 实体 min-y（视觉顶面）
        "up": (lambda ex, ey, ez: u1 + (ex - mnx), lambda ex, ey, ez: v1 - (ez - mnz)),
        # 方块空间 DOWN ← 实体 max-y
        "down": (lambda ex, ey, ez: u2 + (ex - mnx), lambda ex, ey, ez: v1 - (ez - mnz)),
        # 方块空间 EAST(+x) ← 实体 min-x（因为实体渲染 x 被翻转过）
        "east": (lambda ex, ey, ez: u1 - (ez - mnz), lambda ex, ey, ez: v1 + (ey - mny)),
        # 方块空间 WEST(−x) ← 实体 max-x
        "west": (lambda ex, ey, ez: u2 + (ez - mnz), lambda ex, ey, ez: v1 + (ey - mny)),
        # 方块空间 NORTH(−z) ← 实体 min-z
        "north": (lambda ex, ey, ez: u1 + (ex - mnx), lambda ex, ey, ez: v1 + (ey - mny)),
        # 方块空间 SOUTH(+z) ← 实体 max-z
        "south": (lambda ex, ey, ez: u3 - (ex - mnx), lambda ex, ey, ez: v1 + (ey - mny)),
    }


# 方块模型每个面的 uv 方向（defauLtFaceUV 的语义）：(u 轴, u 符号, v 轴, v 符号)
FACE_AXES = {
    "up": ("x", +1, "z", +1),
    "down": ("x", +1, "z", -1),
    "north": ("x", -1, "y", -1),
    "south": ("x", +1, "y", -1),
    "west": ("z", +1, "y", -1),
    "east": ("z", -1, "y", -1),
}


def element_for_box(box, to_model):
    """把一个实体盒子转成方块模型的一个 element（含 6 个面的 uv）。to_model: 实体坐标 → 模型坐标。"""
    u, v, mnx, mny, mnz, dx, dy, dz, _ = box
    uv_f = entity_uv_faces(box)

    def pt(ex, ey, ez):
        return [round(c, 4) for c in to_model(ex, ey, ez)]

    corners_entity = {
        "x": {0: mnx, 1: mnx + dx}, "y": {0: mny, 1: mny + dy}, "z": {0: mnz, 1: mnz + dz},
    }
    faces = {}
    for name, (uax, usgn, vax, vsgn) in FACE_AXES.items():
        fu, fv = uv_f[name]
        fixed = ({"x", "y", "z"} - {uax, vax}).pop()

        def corner(u_idx, v_idx):
            c = {}
            c[uax] = corners_entity[uax][u_idx]
            c[vax] = corners_entity[vax][v_idx]
            c[fixed] = next(iter(corners_entity[fixed].values()))
            return c

        # uv 槽位：v0=(minU,minV) v1=(minU,maxV) v2=(maxU,maxV) v3=(maxU,minV)
        # 其中 minU 在 u 轴的符号端：sign>0 取小端，sign<0 取大端
        u_lo, u_hi = (0, 1) if usgn > 0 else (1, 0)
        v_lo, v_hi = (0, 1) if vsgn > 0 else (1, 0)
        c_min = corner(u_lo, v_lo)     # (minU, minV)
        c_max = corner(u_hi, v_hi)     # (maxU, maxV)
        px = lambda c, fn: fn(c["x"], c["y"], c["z"])

        def uvjson(c):
            return [round(px(c, fu) / TEX_PER_UNIT_U, 3), round(px(c, fv) / TEX_PER_UNIT_V, 3)]

        faces[name] = {"uv": uvjson(c_min) + uvjson(c_max), "texture": "#tex"}

    # 方块空间的 from/to（取 8 个角点的包围盒）
    pts = [pt(mnx + (dx if i & 1 else 0), mny + (dy if i & 2 else 0), mnz + (dz if i & 4 else 0))
           for i in range(8)]
    frm = [round(min(p[k] for p in pts), 4) for k in range(3)]
    to = [round(max(p[k] for p in pts), 4) for k in range(3)]
    return {"from": frm, "to": to, "faces": faces}


def rot_vec(rot, p):
    """按 MC 的 display 旋转顺序转一个向量：**先 Z、再 Y、最后 X**（v' = Rx·Ry·Rz·v）。

    依据：① 原版 ItemTransform.apply 依次 mulPose(XP/YP/ZP)，PoseStack 后乘 ⇒ 矩阵 qx·qy·qz
    ⇒ 向量上 Z 最先；② Blockbench 显示预览（three.js Euler 'XYZ' → Rx·Ry·Rz）同构；
    ③ 实机三轮反馈全吻合（2026-10-12）。旧注释写的“X→Y→Z”是把代码顺序当成了作用顺序 —— 错过三轮。
    """
    x, y, z = p
    a = math.radians(rot[2])
    x, y = x * math.cos(a) - y * math.sin(a), x * math.sin(a) + y * math.cos(a)
    a = math.radians(rot[1])
    x, z = x * math.cos(a) + z * math.sin(a), -x * math.sin(a) + z * math.cos(a)
    a = math.radians(rot[0])
    y, z = y * math.cos(a) - z * math.sin(a), y * math.sin(a) + z * math.cos(a)
    return (x, y, z)


def board_texture(board, variant):
    """物品模型只能引用 textures/item/（entity/ 不进物品图集 → 图标紫黑缺失）。"""
    tex = f"skis:item/{'ski_board' if board == 'modern_ski' else 'snowboard'}"
    if variant != BASE:
        tex += f"_{variant}"
    return tex


def build_gui_model(board):
    """生成一个板种的 **GUI 图标基模型**（`<id>_base_gui.json`，贴图用基础款）。

    几何流程：实体空间 → 方块空间（居中到原点）→ **按 display 旋转算投影**，据此定缩放到一格
    （11 单位，留出旋转余量）→ 平移回 (8,8,8)。旋转交给模型的 display，不在坐标里烘焙。

    <p>款式差异只有两行贴图，所以 6 款共用这一份（款式文件只写 parent + textures）。
    """
    boxes = collect(board)
    to_block = lambda ex, ey, ez: (ex, 24.0 - ey, ez)   # 不做 x 镜像（与脚上视图的斜向一致）
    rot = GUI_DISPLAY[board]["rotation"]

    def corners_of(b):
        return [to_block(b[2] + (b[5] if i & 1 else 0), b[3] + (b[6] if i & 2 else 0),
                         b[4] + (b[7] if i & 4 else 0)) for i in range(8)]

    pts = [p for b in boxes for p in corners_of(b)]
    lo = [min(p[k] for p in pts) for k in range(3)]
    hi = [max(p[k] for p in pts) for k in range(3)]
    center = [(lo[k] + hi[k]) / 2.0 for k in range(3)]
    rel = [(p[0] - center[0], p[1] - center[1], p[2] - center[2]) for p in pts]
    spun = [rot_vec(rot, p) for p in rel]
    spans = [max(p[k] for p in spun) - min(p[k] for p in spun) for k in range(3)]
    scale = 11.0 / max(spans)
    # 旋转后的包围盒中心回到 (8,8,8)：把修正量放回「旋转前」的坐标里（offs 保持 8）
    pcen = [(max(p[k] for p in spun) + min(p[k] for p in spun)) / 2.0 for k in range(3)]
    fix = rot_vec([-rot[0], -rot[1], -rot[2]], (-pcen[0], -pcen[1], -pcen[2]))
    offs = [8.0, 8.0, 8.0]

    def to_model(ex, ey, ez):
        p = to_block(ex, ey, ez)
        return tuple((p[k] - center[k] + fix[k]) * scale + offs[k] for k in range(3))

    # 物品模型只能引用 textures/item/（entity/ 不进物品图集 → 图标紫黑缺失）
    tex = board_texture(board, BASE)
    return {
        "parent": "minecraft:item/handheld",
        "display": {"gui": GUI_DISPLAY[board]},
        "textures": {"tex": tex, "particle": tex},
        "elements": [element_for_box(b, to_model) for b in boxes],
    }


# ------------------------------------------- 手上/地面模型（脚上几何、无鞋、原尺寸）
def build_hand_model(board):
    """手（1/3 人称）与地面等上下文用：**脚上模型的原尺寸几何**，去掉雪鞋、不缩放。

    - 几何与脚上完全一致（collect 已按 WITH_BOOTS 排除雪鞋），只做「实体空间 → 方块空间 → 居中 (8,8,8)」；
    - 不做图标那种 11 格适配缩放 —— 手上要的是真板尺寸（双板全长 26 单位 ≈ 162 cm）；
    - GUI 仍走图标模型：items/ 定义按 display_context 分流（gui → 图标，其余 → 本模型）；
    - display 竖持 [90,0,0]（顺序先 Z 后 X ⇒ 板面朝镜头 + 竖起来），pos/scale 见 HAND_DISPLAY。
    """
    boxes = collect(board)
    to_block = lambda ex, ey, ez: (ex, 24.0 - ey, ez)
    pts = [to_block(b[2] + (b[5] if i & 1 else 0), b[3] + (b[6] if i & 2 else 0),
                    b[4] + (b[7] if i & 4 else 0))
           for b in boxes for i in range(8)]
    center = [(min(p[k] for p in pts) + max(p[k] for p in pts)) / 2.0 for k in range(3)]

    def to_model(ex, ey, ez):
        p = to_block(ex, ey, ez)
        return tuple(p[k] - center[k] + 8.0 for k in range(3))

    tex = board_texture(board, BASE)
    return {
        "parent": "minecraft:item/handheld",
        "display": dict(HAND_DISPLAY),
        "textures": {"tex": tex, "particle": tex},
        "elements": [element_for_box(b, to_model) for b in boxes],
    }


def build_variant_model(base, board, variant):
    """款式文件：只写 `parent` + 两行贴图（几何与 display 全部继承基模型）。

    解析后与「整份复制 + 换两行贴图」逐字段相同 —— 模型继承对 `textures` 是逐键合并（子覆盖父），
    对 `elements` / `display` 是整块覆盖或逐键覆盖（款式文件两者都不写 ⇒ 全部继承）。

    @param base 基模型名（`<id>_base_gui` / `<id>_base_hand`，不带命名空间）
    """
    tex = board_texture(board, variant)
    return {
        "parent": f"skis:item/{base}",
        "textures": {"tex": tex, "particle": tex},
    }


# ----------------------------------------------------------------- 滑雪杖 GUI 模型
def build_pole_gui():
    """滑雪杖：把手上那根真 3D 杖缩进一格（uv 照抄原模型，只改几何坐标）。"""
    src = json.load(open(os.path.join(MODELS, "ski_pole.json"), encoding="utf-8"))
    els = src["elements"]
    ys = [c for e in els for c in (e["from"][1], e["to"][1])]
    zs = [c for e in els for c in (e["from"][2], e["to"][2])]
    xs = [c for e in els for c in (e["from"][0], e["to"][0])]
    span_y = max(ys) - min(ys)
    scale = 12.0 / span_y
    cx = 8.0 - (min(xs) + max(xs)) / 2.0 * scale
    cy = 8.0 - (min(ys) + max(ys)) / 2.0 * scale
    cz = 8.0 - (min(zs) + max(zs)) / 2.0 * scale
    out = []
    for e in els:
        out.append({
            "from": [round(e["from"][0] * scale + cx, 4), round(e["from"][1] * scale + cy, 4),
                     round(e["from"][2] * scale + cz, 4)],
            "to": [round(e["to"][0] * scale + cx, 4), round(e["to"][1] * scale + cy, 4),
                   round(e["to"][2] * scale + cz, 4)],
            "faces": e["faces"],
        })
    return {
        "textures": src["textures"],
        "display": {"gui": {"rotation": [6, 22, -8], "translation": [0, 0, 0], "scale": [1, 1, 1]}},
        "elements": out,
    }


def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        json.dump(data, fh, ensure_ascii=False, indent=2)
        fh.write("\n")
    print("written:", os.path.relpath(path, ROOT))


def main():
    dry = "--dry" in sys.argv
    for board in ("modern_ski", "snowboard"):
        # 每个板种两个基模型（GUI 图标缩放版 / 手上原尺寸版），6 款共用
        gui_base = f"{board}_base_gui"
        hand_base = f"{board}_base_hand"
        if not dry:
            write_json(os.path.join(MODELS, f"{gui_base}.json"), build_gui_model(board))
            write_json(os.path.join(MODELS, f"{hand_base}.json"), build_hand_model(board))
        for variant in VARIANTS:
            sfx = "" if variant == BASE else "_" + variant
            if not dry:
                write_json(os.path.join(MODELS, f"{board}{sfx}.json"),
                           build_variant_model(gui_base, board, variant))
                write_json(os.path.join(MODELS, f"{board}{sfx}_hand.json"),
                           build_variant_model(hand_base, board, variant))
    if not dry:
        write_json(os.path.join(MODELS, "ski_pole_gui.json"), build_pole_gui())
    print("done", "(dry)" if dry else "")


if __name__ == "__main__":
    main()
