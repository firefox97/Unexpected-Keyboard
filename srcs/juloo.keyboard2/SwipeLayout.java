package juloo.keyboard2;

import java.util.ArrayList;
import java.util.List;

/** The layout used for swipe typing, where words are typed by drawing a
    path over the letter keys. */
public final class SwipeLayout
{
  /** Whether a path can be drawn over the key: a letter key. Other keys,
      like the backspace or the bottom row, are pressed and swiped as
      usual. */
  public static boolean is_swipe_key(KeyboardData.Key k)
  {
    KeyValue v = k.keys[0];
    return k.role == KeyboardData.Key.Role.Normal && v != null
      && v.getKind() == KeyValue.Kind.Char && Character.isLetter(v.getChar());
  }

  /** The swipe layout made from a text layout, after [LayoutModifier] added
      the bottom row and the extra keys. Letter keys keep only their letter,
      as their corners can't be reached. Keys that switch to other modes or
      open something are moved from their corners to free corners of the
      other keys. The swipe key becomes the key going back to typing. */
  public static KeyboardData derive(KeyboardData kw)
  {
    final KeyValue back = KeyValue.getKeyByName("switch_text");
    final List<KeyValue> displaced = new ArrayList<KeyValue>();
    kw = kw.mapKeys(new KeyboardData.MapKey() {
      public KeyboardData.Key apply(KeyboardData.Key k)
      {
        boolean swipe_key = is_swipe_key(k);
        for (int i = 0; i < k.keys.length; i++)
        {
          KeyValue v = k.keys[i];
          if (v == null)
            continue;
          if (is_swipe_toggle(v))
            v = back;
          if (swipe_key && i != 0)
          {
            if (v.getKind() == KeyValue.Kind.Event && !displaced.contains(v))
              displaced.add(v);
            v = null;
          }
          k = k.withKeyValue(i, v);
        }
        return k;
      }
    });
    if (kw.findKeyWithValue(back) == null && !displaced.contains(back))
      displaced.add(0, back);
    return place_in_free_corners(kw, displaced).with_swipe_typing(true);
  }

  static boolean is_swipe_toggle(KeyValue v)
  {
    return v.getKind() == KeyValue.Kind.Event
      && v.getEvent() == KeyValue.Event.SWITCH_SWIPE;
  }

  /** Put [kvs] on free corners of the keys that aren't letters, starting
      from the bottom row. Keys that don't fit are dropped. */
  static KeyboardData place_in_free_corners(KeyboardData kw, List<KeyValue> kvs)
  {
    if (kvs.isEmpty())
      return kw;
    ArrayList<KeyboardData.Row> rows = new ArrayList<KeyboardData.Row>(kw.rows);
    int next = 0;
    for (int r = rows.size() - 1; r >= 0 && next < kvs.size(); r--)
    {
      KeyboardData.Row row = rows.get(r);
      ArrayList<KeyboardData.Key> keys = new ArrayList<KeyboardData.Key>(row.keys);
      for (int c = 0; c < keys.size() && next < kvs.size(); c++)
      {
        KeyboardData.Key k = keys.get(c);
        if (is_swipe_key(k) || k.keys[0] == null)
          continue;
        for (int i = 1; i <= 4 && next < kvs.size(); i++)
          if (k.keys[i] == null)
            k = k.withKeyValue(i, kvs.get(next++));
        keys.set(c, k);
      }
      rows.set(r, row.with_keys(keys));
    }
    return kw.with_rows(rows);
  }
}
