package jp.nicoreader;

/** Adjusts the base for the next comment; never modifies a playing clip. */
final class AutoSpeed {
 static final int START=50, RATE=300, MAX=300;

 static int resolve(int base, boolean enabled, long pending, int start, int rate, int max){
  if(!enabled||pending<=start||max<=base)return base;
  // The Windows β21 curve uses 100 speed points per rate characters.
  double additional=(pending-start)/(double)rate*100;
  return base+(int)Math.min(max-base,additional);
 }
}
