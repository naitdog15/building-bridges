"""Runs the approved Python prototypes (semantics untouched: their source is exec'd minus the trailing main() call),
writes reference PNGs to docs/cac/parity/py, then diffs against Java PNGs in parity/java (and java vs java2 for determinism)."""
import io, os, sys, zipfile, hashlib, json
from PIL import Image
REF = r"C:\Users\Kuromi\Documents\minecraft\temog-port-\_reference\building-bridges\docs\cac"
PAR = os.path.join(REF, "parity")
PROTO = os.path.join(REF, "prototype")

def load_proto(name):
    src = open(os.path.join(PROTO, name), encoding="utf-8").read().rstrip()
    assert src.endswith("main()")
    ns = {"__file__": os.path.join(PROTO, name), "__name__": "proto"}
    exec(compile(src[:-len("main()")], name, "exec"), ns)
    return ns

sn = load_proto("snail_palette_transfer.py")
df = load_proto("dragonfly_palette_transfer.py")
MODS = sn["MODS"]; zc = zipfile.ZipFile(sn["CAC"]); zn = zipfile.ZipFile(sn["NAT"])
C = "assets/crittersandcompanions/"; N = "assets/naturalist/"
os.makedirs(os.path.join(PAR, "py"), exist_ok=True)
checks = []  # (name, ok, detail)

def img(z, n): return Image.open(io.BytesIO(z.read(n))).convert("RGBA")
def px(im): return list(im.getdata())

jobs = []  # (outname, src_px, ref_px, mask_or_None)
nat_mask = sn["shell_mask"](zn.read(N+"geo/entity/snail.geo.json").decode(), {"shell"}, 64, 64)
ad_mask = sn["shell_mask"](zc.read(C+"geo/entity/snail.geo.json").decode(), {"body_2"}, 64, 64)
bb_mask = sn["shell_mask"](zc.read(C+"geo/entity/baby_snail.geo.json").decode(), {"body_2"}, 32, 32)
baby = px(img(zc, C+"textures/entity/baby_snail.png"))
for ci, name in enumerate(sn["COLOURS"]):
    nimg = px(img(zn, N+f"textures/entity/snail/{name}.png"))
    ramp = [p for i, p in enumerate(nimg) if nat_mask[i] and p[3] > 0]
    for v in (1, 2, 3):
        src = px(img(zc, C+f"textures/entity/snail_{v}.png"))
        jobs.append((f"snail_{name}_{v}.png", 64, src, sn["transfer"](src, ad_mask, ramp), ad_mask))
    jobs.append((f"snail_{name}_baby.png", 32, baby, sn["transfer"](baby, bb_mask, ramp), bb_mask))

pal = json.load(open(df["PAL"]))
dsrc = img(zc, C+"textures/entity/dragonfly.png")
for i, name in enumerate(("blue", "green", "red")):
    o, m = df["recolour"](dsrc, pal, pal["variants"][name])
    mask = [(x, y) in m for y in range(64) for x in range(64)]
    jobs.append((f"dragonfly_{i}_{name}.png", 64, px(dsrc), px(o), mask))

def sha(p): return hashlib.sha256(open(p, "rb").read()).hexdigest()
rows = []; total_diff = 0
for fn, w, src, ref, mask in jobs:
    Image.frombytes("RGBA", (w, w), bytes(b for p in ref for b in p)).save(os.path.join(PAR, "py", fn))
    jp = os.path.join(PAR, "java", fn)
    jim = Image.open(jp); assert jim.mode == "RGBA" and jim.size == (w, w), (fn, jim.mode, jim.size)
    jpx = px(jim)
    diff = [i for i in range(w*w) if jpx[i] != ref[i]]
    alpha_bad = sum(1 for i in range(w*w) if jpx[i][3] != src[i][3])
    nonmask_bad = sum(1 for i in range(w*w) if not mask[i] and jpx[i] != src[i])
    changed = sum(1 for i in range(w*w) if mask[i] and src[i][3] > 0)
    det = sha(jp) == sha(os.path.join(PAR, "java2", fn))
    rows.append((fn, w*w, changed, len(diff), alpha_bad, nonmask_bad, det))
    total_diff += len(diff)
    if diff and len(diff) <= 6 or (diff and fn.startswith("dragonfly")):
        for i in diff[:6]: print("  DIFF", fn, (i % w, i // w), "src", src[i], "java", jpx[i], "py", ref[i])

print(f"{'output':34s}{'px':>6s}{'masked':>7s}{'diff':>6s}{'alphaX':>7s}{'nonmaskX':>9s} det")
for r in rows: print(f"{r[0]:34s}{r[1]:6d}{r[2]:7d}{r[3]:6d}{r[4]:7d}{r[5]:9d} {r[6]}")
print("outputs:", len(rows), "total differing px:", total_diff,
      "| outputs with diff:", sum(1 for r in rows if r[3]), "| alpha mismatches:", sum(r[4] for r in rows),
      "| non-mask changed:", sum(r[5] for r in rows), "| nondeterministic:", sum(1 for r in rows if not r[6]))
