package studio.tbx.camera;
/** Separate shadow recovery; never changes the exposure controller. */
final class TBXShadow {
  static int[] lut(int strength){int[] d=new int[256];float s=Math.max(0,Math.min(100,strength))/100f;
    for(int i=0;i<256;i++){float v=i/255f;float f=Math.max(0f,1f-v/.82f);float black=Math.min(1f,v/.06f);
      d[i]=Math.round(255*.30f*s*(float)Math.sqrt(v)*f*f*black);}
    return d;
  }
  static int apply(int color,int[] delta){int r=(color>>>16)&255,g=(color>>>8)&255,b=color&255;
    int l=(54*r+183*g+19*b+128)>>8;int peak=Math.max(r,Math.max(g,b));
    int head=Math.max(0,Math.min(255,(245-peak)*255/65));int add=(delta[l]*head+127)/255;
    return (color&0xff000000)|(Math.min(255,r+add)<<16)|(Math.min(255,g+add)<<8)|Math.min(255,b+add);
  }
  static int[][][] cube(int strength){int n=33;int[][][] cube=new int[n][n][n];int[] d=lut(strength);
    for(int r=0;r<n;r++)for(int g=0;g<n;g++)for(int b=0;b<n;b++)cube[r][g][b]=apply(0xff000000|(Math.round(r*255f/(n-1))<<16)|(Math.round(g*255f/(n-1))<<8)|Math.round(b*255f/(n-1)),d);
    return cube;
  }
}
