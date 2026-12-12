package juloo.keyboard2.suggestions;

import java.util.ArrayList;
import java.util.List;

/** Find the words that a finger path drawn over the keys might mean. Free of
    Android and dictionary dependencies.

    The path is the list of points the finger went through, in the same unit
    as [Autocorrect.KeyPositions]: key widths horizontally and rows
    vertically.

    Candidates are words whose letters the path passes near, in order,
    starting near the first point and ending near the last. Walking the
    dictionary by prefix keeps this cheap. They are then ranked by how close
    the path is to the ideal path going through the centers of their letters,
    and by their frequency. */
public final class SwipeDecoder
{
  public static interface Lookup extends Autocorrect.Lookup
  {
    /** Whether some word in the dictionary starts with [prefix]. */
    public boolean has_prefix(String prefix);
  }

  /** How close, in keys, the path must come to a key for its letter to be
      part of the word. A path between two keys counts for both. */
  static final float NEAR = 0.75f;
  /** How close the start and the end of the path must be to the first and
      last letters. Ends are sloppier than the middle. */
  static final float END_NEAR = 0.9f;
  /** Weight of the distance between the ends of the path and the first and
      last letters, which are aimed at more carefully than the rest. */
  static final float END_WEIGHT = 1.5f;
  /** Points the path is resampled into, before being compared. */
  static final int SAMPLES = 32;
  /** Distance between the points used to find the keys the path passes
      near, in keys. */
  static final float STEP = 0.2f;
  /** Weight of the mean distance between the path and a word's ideal path,
      in keys, against the word's frequency (0 to 15). */
  static final float SHAPE_WEIGHT = 4.f;
  static final float FREQ_WEIGHT = 0.12f;
  /** Bound the work done for one path. */
  static final int MAX_LOOKUPS = 40000;
  static final int MAX_LENGTH = 24;

  /** The [count] most likely words, best first. Empty if none. */
  public static String[] decode(float[] xs, float[] ys, int n,
      Autocorrect.KeyPositions keys, Lookup dict, int count)
  {
    if (n < 1 || keys.letters().isEmpty())
      return new String[0];
    SwipeDecoder d = new SwipeDecoder(xs, ys, n, keys, dict, count);
    d.search(new StringBuilder(), 0);
    return d.results();
  }

  final float[] _px, _py; // The path, with points [STEP] apart.
  final float[][] _shape; // The path resampled for comparison.
  final String _letters;
  final float[][] _centers; // Center of each letter in [_letters].
  final int[][] _near; // Indexes of the path points near each letter.
  final Autocorrect.KeyPositions _keys;
  final Lookup _dict;
  final int _count;
  int _lookups = 0;
  final List<String> _words = new ArrayList<String>();
  final List<Float> _costs = new ArrayList<Float>();

  SwipeDecoder(float[] xs, float[] ys, int n, Autocorrect.KeyPositions keys,
      Lookup dict, int count)
  {
    float[][] p = resample_by_step(xs, ys, n, STEP);
    _px = p[0];
    _py = p[1];
    _shape = resample(xs, ys, n, SAMPLES);
    _keys = keys;
    _dict = dict;
    _count = count;
    _letters = keys.letters();
    int nl = _letters.length();
    _centers = new float[nl][];
    _near = new int[nl][];
    for (int l = 0; l < nl; l++)
    {
      float[] c = keys.pos(_letters.charAt(l));
      _centers[l] = c;
      int[] idx = new int[_px.length];
      int k = 0;
      for (int i = 0; i < _px.length; i++)
        if (dist(_px[i], _py[i], c[0], c[1]) < NEAR)
          idx[k++] = i;
      int[] near = new int[k];
      System.arraycopy(idx, 0, near, 0, k);
      _near[l] = near;
    }
  }

  /** Extend [prefix] with the letters the path passes near after point
      [i]. */
  void search(StringBuilder prefix, int i)
  {
    int len = prefix.length();
    if (len >= MAX_LENGTH)
      return;
    int last = _px.length - 1;
    for (int l = 0; l < _letters.length(); l++)
    {
      if (_lookups >= MAX_LOOKUPS)
        return;
      char c = _letters.charAt(l);
      float[] center = _centers[l];
      int j;
      if (len == 0)
      {
        if (dist(_px[0], _py[0], center[0], center[1]) >= END_NEAR)
          continue;
        j = 0;
      }
      else
      {
        // A letter can be doubled but not tripled.
        if (len >= 2 && prefix.charAt(len - 1) == c
            && prefix.charAt(len - 2) == c)
          continue;
        j = first_at_or_after(_near[l], i);
        if (j < 0)
          continue;
      }
      prefix.append(c);
      String p = prefix.toString();
      _lookups++;
      if (_dict.has_prefix(p))
      {
        if (dist(_px[last], _py[last], center[0], center[1]) < END_NEAR)
          consider(p);
        search(prefix, j);
      }
      prefix.setLength(len);
    }
  }

  void consider(String w)
  {
    int freq = _dict.score(w);
    if (freq < 0)
      return;
    String form = _dict.form(w);
    float cost = SHAPE_WEIGHT * shape_distance(w) + END_WEIGHT * end_distance(w)
      - FREQ_WEIGHT * freq;
    int prev = _words.indexOf(form);
    if (prev >= 0)
    {
      if (_costs.get(prev) <= cost)
        return;
      _words.remove(prev);
      _costs.remove(prev);
    }
    int i = 0;
    while (i < _costs.size() && _costs.get(i) <= cost)
      i++;
    if (i >= _count)
      return;
    _words.add(i, form);
    _costs.add(i, cost);
    if (_words.size() > _count)
    {
      _words.remove(_count);
      _costs.remove(_count);
    }
  }

  String[] results()
  {
    return _words.toArray(new String[0]);
  }

  /** Distance from the start of the path to the first letter plus from the
      end to the last letter. */
  float end_distance(String w)
  {
    int last = _px.length - 1;
    float[] a = _keys.pos(w.charAt(0));
    float[] b = _keys.pos(w.charAt(w.length() - 1));
    return dist(_px[0], _py[0], a[0], a[1])
      + dist(_px[last], _py[last], b[0], b[1]);
  }

  /** Mean distance between the path and the ideal path of [w]. */
  float shape_distance(String w)
  {
    float[] xs = new float[w.length()];
    float[] ys = new float[w.length()];
    int n = 0;
    for (int i = 0; i < w.length(); i++)
    {
      char c = w.charAt(i);
      if (i > 0 && c == w.charAt(i - 1))
        continue;
      float[] p = _keys.pos(c);
      xs[n] = p[0];
      ys[n] = p[1];
      n++;
    }
    float[][] ideal = resample(xs, ys, n, SAMPLES);
    float sum = 0.f;
    for (int i = 0; i < SAMPLES; i++)
      sum += dist(ideal[0][i], ideal[1][i], _shape[0][i], _shape[1][i]);
    return sum / SAMPLES;
  }

  /** Index of the first element of [sorted] that is [>= i], or [-1]. Returns
      the element, not its index. */
  static int first_at_or_after(int[] sorted, int i)
  {
    int lo = 0, hi = sorted.length;
    while (lo < hi)
    {
      int mid = (lo + hi) >>> 1;
      if (sorted[mid] < i)
        lo = mid + 1;
      else
        hi = mid;
    }
    return (lo < sorted.length) ? sorted[lo] : -1;
  }

  static float dist(float x1, float y1, float x2, float y2)
  {
    float dx = x1 - x2, dy = y1 - y2;
    return (float)Math.sqrt(dx * dx + dy * dy);
  }

  static float length(float[] xs, float[] ys, int n)
  {
    float l = 0.f;
    for (int i = 1; i < n; i++)
      l += dist(xs[i - 1], ys[i - 1], xs[i], ys[i]);
    return l;
  }

  /** [count] points evenly spaced along the path. */
  static float[][] resample(float[] xs, float[] ys, int n, int count)
  {
    float total = length(xs, ys, n);
    float step = (count > 1) ? total / (count - 1) : 0.f;
    return walk(xs, ys, n, step, count);
  }

  /** Points [step] apart along the path, including both ends. */
  static float[][] resample_by_step(float[] xs, float[] ys, int n, float step)
  {
    float total = length(xs, ys, n);
    int count = Math.max(2, (int)Math.ceil(total / step) + 1);
    return walk(xs, ys, n, total / (count - 1), count);
  }

  static float[][] walk(float[] xs, float[] ys, int n, float step, int count)
  {
    float[] rx = new float[count];
    float[] ry = new float[count];
    int seg = 0; // The current segment goes from point [seg] to [seg + 1].
    float seg_start = 0.f; // Distance along the path where [seg] starts.
    for (int k = 0; k < count; k++)
    {
      float target = step * k;
      while (seg < n - 2)
      {
        float l = dist(xs[seg], ys[seg], xs[seg + 1], ys[seg + 1]);
        if (seg_start + l >= target)
          break;
        seg_start += l;
        seg++;
      }
      if (n < 2)
      {
        rx[k] = xs[0];
        ry[k] = ys[0];
        continue;
      }
      float l = dist(xs[seg], ys[seg], xs[seg + 1], ys[seg + 1]);
      float t = (l > 0.f) ? (target - seg_start) / l : 0.f;
      t = Math.max(0.f, Math.min(1.f, t));
      rx[k] = xs[seg] + (xs[seg + 1] - xs[seg]) * t;
      ry[k] = ys[seg] + (ys[seg + 1] - ys[seg]) * t;
    }
    return new float[][]{ rx, ry };
  }
}
