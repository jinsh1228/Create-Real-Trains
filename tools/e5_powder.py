"""Create the E5 powder sprite. Reproducible, original procedural game texture."""
from pathlib import Path
import numpy as np
from PIL import Image

def generate():
    size = 128
    y, x = np.mgrid[-1:1:complex(size), -1:1:complex(size)]
    rnd = np.random.default_rng(514)
    cloud = np.zeros_like(x)
    for n, gain in [(5,.33),(9,.26),(18,.20),(36,.13),(72,.08)]:
        field = rnd.uniform(-1, 1, (n, n)).astype('f')
        cloud += np.asarray(Image.fromarray(field).resize((size,size), Image.Resampling.BICUBIC)) * gain
    radius = np.hypot(x, y)
    envelope = np.clip(1-radius**1.65, 0, 1)**1.8
    alpha = envelope * np.clip(.86 + cloud * 1.2, 0, 1.25)
    out = np.full((size,size,4),255, dtype=np.uint8)
    out[:,:,3] = np.clip(alpha*255, 0, 255).astype(np.uint8)
    target = Path(__file__).resolve().parents[1]/'src/main/resources/assets/create_real_trains/textures/car/e5_powder.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(out).save(target, optimize=True)

if __name__ == '__main__':
    generate()
