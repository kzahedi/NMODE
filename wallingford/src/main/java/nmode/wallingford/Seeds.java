package nmode.wallingford;

import java.util.SplittableRandom;

/**
 * Random numbers that depend only on the seed of the run and on what they are for, not on the order in which things
 * happen. So a run gives the same result on one core or on many, and any individual can be made again later.
 */
final class Seeds {
  static final int MUTATION = 1;
  static final int SELECTION = 2;
  static final int TRIAL = 3;
  static final int MATE = 4;

  private Seeds() {}

  static long of(long seed, long... purpose) {
    long hash = mix(seed + 0x9e3779b97f4a7c15L);
    for (long part : purpose) {
      hash = mix(hash * 31 + part + 0x9e3779b97f4a7c15L);
    }
    return hash;
  }

  static SplittableRandom random(long seed, long... purpose) {
    return new SplittableRandom(of(seed, purpose));
  }

  /** Spreads the change of one bit over all bits (the finaliser of SplitMix64). */
  private static long mix(long z) {
    z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
    z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
    return z ^ (z >>> 31);
  }
}
