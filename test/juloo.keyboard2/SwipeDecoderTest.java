package juloo.keyboard2;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import juloo.keyboard2.suggestions.Autocorrect;
import juloo.keyboard2.suggestions.SwipeDecoder;
import org.junit.Test;
import static org.junit.Assert.*;

public class SwipeDecoderTest
{
  public SwipeDecoderTest() {}

  static final String[] ROWS = { "qwertyuiop", "asdfghjkl", "zxcvbnm" };
  static final float[] ROW_SHIFT = { 0.f, 0.5f, 1.5f };

  static Autocorrect.KeyPositions qwerty()
  {
    Autocorrect.KeyPositions kp = new Autocorrect.KeyPositions();
    for (int r = 0; r < ROWS.length; r++)
      for (int i = 0; i < ROWS[r].length(); i++)
        kp.add(ROWS[r].charAt(i), ROW_SHIFT[r] + i + 0.5f, r + 0.5f);
    return kp;
  }

  /** A small dictionary, with frequencies. */
  static final class Dict implements SwipeDecoder.Lookup
  {
    final Map<String, Integer> words = new HashMap<String, Integer>();
    Dict(Object... wf)
    {
      for (int i = 0; i < wf.length; i += 2)
        words.put((String)wf[i], (Integer)wf[i + 1]);
    }
    public boolean has_prefix(String p)
    {
      for (String w : words.keySet())
        if (w.startsWith(p))
          return true;
      return false;
    }
    public int score(String w)
    {
      Integer f = words.get(w);
      return (f == null) ? -1 : f;
    }
    public String form(String w) { return w; }
  }

  static final Dict DICT = new Dict(
      "the", 15, "they", 13, "then", 13, "there", 12, "tree", 9, "three", 11,
      "hello", 11, "help", 12, "hell", 8, "ho", 5, "world", 12, "word", 12,
      "would", 13, "good", 13, "food", 11, "quick", 10, "query", 7,
      "keyboard", 9, "key", 11, "swipe", 7, "wipe", 7, "a", 15, "i", 15,
      "too", 13, "to", 15, "top", 11);

  /** A path through the centers of the keys of [w], with a few points
      between each key, and moved by [dx, dy]. */
  static float[][] path(String w, float dx, float dy)
  {
    Autocorrect.KeyPositions kp = qwerty();
    List<float[]> pts = new ArrayList<float[]>();
    float[] prev = null;
    for (int i = 0; i < w.length(); i++)
    {
      float[] p = kp.pos(w.charAt(i));
      if (prev != null)
        for (int s = 1; s < 4; s++)
        {
          float t = s / 4.f;
          pts.add(new float[]{ prev[0] + (p[0] - prev[0]) * t,
            prev[1] + (p[1] - prev[1]) * t });
        }
      pts.add(p);
      prev = p;
    }
    float[] xs = new float[pts.size()];
    float[] ys = new float[pts.size()];
    for (int i = 0; i < xs.length; i++)
    {
      xs[i] = pts.get(i)[0] + dx;
      ys[i] = pts.get(i)[1] + dy;
    }
    return new float[][]{ xs, ys };
  }

  static String[] decode(float[][] p)
  {
    return SwipeDecoder.decode(p[0], p[1], p[0].length, qwerty(), DICT, 5);
  }

  static void assertFirst(String expected, float[][] p)
  {
    String[] r = decode(p);
    assertTrue("no result for " + expected, r.length > 0);
    assertEquals(String.join(",", r), expected, r[0]);
  }

  @Test
  public void exact_paths()
  {
    for (String w : new String[]{ "the", "they", "hello", "world", "would",
        "good", "quick", "keyboard", "swipe", "help", "top" })
      assertFirst(w, path(w, 0.f, 0.f));
  }

  @Test
  public void close_shapes()
  {
    // "three" is almost the path of "the", which is more frequent. It must
    // still be offered.
    String[] r = decode(path("three", 0.f, 0.f));
    assertEquals("the", r[0]);
    assertTrue(String.join(",", r), java.util.Arrays.asList(r).subList(0, 3).contains("three"));
  }

  @Test
  public void sloppy_paths()
  {
    assertFirst("hello", path("hello", 0.3f, 0.2f));
    assertFirst("world", path("world", -0.3f, 0.25f));
    assertFirst("they", path("they", 0.2f, -0.3f));
  }

  @Test
  public void double_letters()
  {
    // The path for "too" is the same as for "to": frequency decides.
    String[] r = decode(path("too", 0.f, 0.f));
    assertTrue(r.length >= 2);
    assertEquals("to", r[0]);
    assertEquals("too", r[1]);
  }

  @Test
  public void no_match()
  {
    assertEquals(0, decode(path("zxq", 0.f, 0.f)).length);
  }
}
