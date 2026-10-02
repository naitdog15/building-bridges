public class SwizzleCheck { public static void main(String[] a){
 // NativeImage 1.20.1 RGBA bytes in memory R,G,B,A little-endian => int 0xAABBGGRR
 int r=0x12,g=0x34,b=0x56,al=0xFE; int abgr=(al<<24)|(b<<16)|(g<<8)|r; int want=(al<<24)|(r<<16)|(g<<8)|b;
 int[] samples={abgr,0x80FFFFFF,0x00000000,0xFF0000FF,0xFF00FF00,0xFFFF0000,0x7FA1B2C3};
 for(int s:samples){ // snail readArgb / dragonfly forward
  int snail=(s&0xFF00FF00)|((s>>16)&0xFF)|((s&0xFF)<<16);
  int dfly=(s&0xFF00FF00)|((s&0xFF)<<16)|((s>>16)&0xFF);
  if(snail!=dfly) throw new Error("variants differ");
  // involution => write-back identical to inverse
  int back=(snail&0xFF00FF00)|((snail>>16)&0xFF)|((snail&0xFF)<<16);
  if(back!=s) throw new Error("not inverse");
 }
 int got=(abgr&0xFF00FF00)|((abgr>>16)&0xFF)|((abgr&0xFF)<<16);
 System.out.printf("abgr=%08X -> argb=%08X expected=%08X %s%n",abgr,got,want,got==want?"OK":"BAD");
 if(got!=want) System.exit(1);}}
