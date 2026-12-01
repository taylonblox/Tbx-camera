package studio.tbx.camera;
/** TBX Light: histogram-based exposure controller and gentle output tone curves. */
final class TBXLight {
  static int percentile(int[] hist,int total,float p){int n=Math.max(1,(int)(total*p)),sum=0;for(int i=0;i<hist.length;i++){sum+=hist[i];if(sum>=n)return i;}return 255;}
  static float target(int[] h,int total,float center){
    int mid=percentile(h,total,.50f),hi=percentile(h,total,.98f),clipped=0;
    for(int i=247;i<256;i++)clipped+=h[i];
    float fraction=(float)clipped/total;
    float subject=.55f*center+.45f*mid;
    if(subject<90)return Math.min(.85f,(90-subject)/80f);
    if(subject>140&&hi>242&&fraction>.055f)return -Math.min(.65f,(subject-140)/100f+.15f);
    return 0f;
  }
  static int tone(int value,int style){if(style==0)return value;float v=value/255f;float t=style==1?v+.045f*4*v*(1-v)*(1-v):v+.065f*(v-.5f)*4*v*(1-v);return Math.max(0,Math.min(255,Math.round(255*t)));}
}
