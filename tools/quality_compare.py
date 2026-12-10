#!/usr/bin/env python3
"""Compare two image frames with PSNR / SSIM.

Usage:
  python quality_compare.py <reference.png> <candidate.png>

Reference frame comes from ref_hi.mp4 (n=90), candidate from an MPV screenshot
of ref_lo.mp4 at the same playback time.
"""
import math
import sys

import numpy as np
from PIL import Image


def psnr(a: np.ndarray, b: np.ndarray) -> float:
    mse = float(np.mean((a - b) ** 2))
    if mse == 0:
        return float("inf")
    return 10.0 * math.log10(255.0 ** 2 / mse)


def ssim(a: np.ndarray, b: np.ndarray) -> float:
    # Simplified global SSIM (single window over the whole frame).
    c1 = (0.01 * 255.0) ** 2
    c2 = (0.03 * 255.0) ** 2
    mu_a, mu_b = a.mean(), b.mean()
    var_a, var_b = a.var(), b.var()
    cov = float(((a - mu_a) * (b - mu_b)).mean())
    return ((2 * mu_a * mu_b + c1) * (2 * cov + c2)) / \
           ((mu_a ** 2 + mu_b ** 2 + c1) * (var_a + var_b + c2))


def main():
    if len(sys.argv) != 3:
        print(__doc__)
        sys.exit(1)
    a = np.asarray(Image.open(sys.argv[1]).convert("L"), dtype=float)
    b = np.asarray(Image.open(sys.argv[2]).convert("L"), dtype=float)
    if a.shape != b.shape:
        print(f"size mismatch: {a.shape} vs {b.shape}")
        sys.exit(1)
    print(f"PSNR = {psnr(a, b):.2f} dB")
    print(f"SSIM = {ssim(a, b):.4f}")


if __name__ == "__main__":
    main()
