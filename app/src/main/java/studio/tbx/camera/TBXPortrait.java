package studio.tbx.camera;
import android.graphics.Bitmap;
import com.google.mlkit.vision.segmentation.SegmentationMask;
import java.nio.FloatBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
/** Optional finishing effects. Does not replace the original portrait blur. */
final class TBXPortrait {
 static float clamp(float v){return Math.max(0,Math.min(1,v));}
 static int channel(int v){return Math.max(0,Math.min(255,v));}
 static int lum(int c){return (54*((c>>>16)&255)+183*((c>>>8)&255)+19*(c&255))>>8;}
 static float mask(float[] m,int mw,int mh,float x,float y){float xx=Math.max(0,Math.min(mw-1,x*mw-.5f)),yy=Math.max(0,Math.min(mh-1,y*mh-.5f));int a=(int)xx,b=(int)yy,c=Math.min(mw-1,a+1),d=Math.min(mh-1,b+1);float fx=xx-a,fy=yy-b;return (m[b*mw+a]*(1-fx)+m[b*mw+c]*fx)*(1-fy)+(m[d*mw+a]*(1-fx)+m[d*mw+c]*fx)*fy;}
 static void apply(Bitmap original,Bitmap out,SegmentationMask segmentation,int strength,boolean circles,boolean studio,int cinema){
  int w=out.getWidth(),h=out.getHeight(),mw=segmentation.getWidth(),mh=segmentation.getHeight();float[] matte=new float[mw*mh];FloatBuffer f=segmentation.getBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer();f.rewind();f.get(matte);
  if(circles&&strength>0)lights(original,out,matte,mw,mh,strength);
  if(!studio&&cinema==0)return;
  int[] row=new int[w];for(int y=0;y<h;y++){out.getPixels(row,0,w,0,y,w,1);for(int x=0;x<w;x++){int c=row[x],r=(c>>>16)&255,g=(c>>>8)&255,b=c&255;float a=mask(matte,mw,mh,(x+.5f)/w,(y+.5f)/h);int l=lum(c);
    int lift=studio?Math.round(16*clamp((a-.35f)/.5f)*(1-l/255f)*(l/255f)*4):0;
    int warm=cinema==1?5:cinema==2?-5:0;int film=cinema==3?Math.round((128-l)*.055f):0;float guard=clamp((250-Math.max(r,Math.max(g,b)))/70f);
    row[x]=0xff000000|(channel(r+Math.round((lift+warm+film)*guard))<<16)|(channel(g+Math.round((lift+film)*guard))<<8)|channel(b+Math.round((lift-warm+film)*guard));}out.setPixels(row,0,w,0,y,w,1);}
 }
 static void lights(Bitmap original,Bitmap out,float[] m,int mw,int mh,int strength){
  int w=out.getWidth(),h=out.getHeight(),sw=Math.max(12,Math.round(w*192f/Math.max(w,h))),sh=Math.max(12,Math.round(h*192f/Math.max(w,h)));
  Bitmap sample=Bitmap.createScaledBitmap(original,sw,sh,true);int[] p=new int[sw*sh];sample.getPixels(p,0,sw,0,0,sw,sh);if(sample!=original)sample.recycle();
  boolean[] seen=new boolean[p.length];int[] q=new int[p.length];ArrayList<float[]> blobs=new ArrayList<>();
  for(int i=0;i<p.length;i++){if(seen[i]||lum(p[i])<208||mask(m,mw,mh,(i%sw+.5f)/sw,(i/sw+.5f)/sh)>.18f)continue;
   int tail=1,head=0;seen[i]=true;q[0]=i;long xx=0,yy=0,rr=0,gg=0,bb=0;int minX=sw,minY=sh,maxX=0,maxY=0;
   while(head<tail){int t=q[head++],x=t%sw,y=t/sw,c=p[t];xx+=x;yy+=y;rr+=(c>>>16)&255;gg+=(c>>>8)&255;bb+=c&255;minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
    for(int k=0;k<4;k++){int nx=x+(k==0?1:k==1?-1:0),ny=y+(k==2?1:k==3?-1:0);if(nx<0||nx>=sw||ny<0||ny>=sh)continue;int n=ny*sw+nx;if(!seen[n]&&lum(p[n])>=208&&mask(m,mw,mh,(nx+.5f)/sw,(ny+.5f)/sh)<.18f){seen[n]=true;q[tail++]=n;}}
   }
   if(tail<2||tail>p.length*.012||Math.max(maxX-minX,maxY-minY)>Math.min(sw,sh)*.16f||Math.max(maxX-minX+1,maxY-minY+1)>3*Math.min(maxX-minX+1,maxY-minY+1))continue;
   float cx=(xx/(float)tail+.5f)/sw,cy=(yy/(float)tail+.5f)/sh;int center=(int)(cy*sh)*sw+(int)(cx*sw);int ring=0,count=0,rad=Math.max(4,(int)Math.sqrt(tail)*3);for(int j=0;j<8;j++){double angle=j*Math.PI/4;int x=(int)(cx*sw+Math.cos(angle)*rad),y=(int)(cy*sh+Math.sin(angle)*rad);if(x>=0&&x<sw&&y>=0&&y<sh){ring+=lum(p[y*sw+x]);count++;}}
   if(count<4||ring/(float)count>185)continue;blobs.add(new float[]{cx,cy,tail,rr/(float)tail,gg/(float)tail,bb/(float)tail});}
  blobs.sort((a,b)->Float.compare(b[2],a[2]));
  for(int i=0;i<Math.min(32,blobs.size());i++){float[] v=blobs.get(i);float cx=v[0]*w,cy=v[1]*h,rad=Math.min(Math.min(w,h)*.06f,Math.max(Math.min(w,h)*.008f,(float)Math.sqrt(v[2]/Math.PI)*w/sw*(.75f+strength*.023f)));int left=Math.max(0,(int)(cx-rad-1)),right=Math.min(w,(int)(cx+rad+2)),top=Math.max(0,(int)(cy-rad-1)),bottom=Math.min(h,(int)(cy+rad+2));if(right<=left)continue;int[] row=new int[right-left];
   for(int y=top;y<bottom;y++){out.getPixels(row,0,row.length,left,y,row.length,1);for(int x=left;x<right;x++){float dx=(x+.5f-cx)/rad,dy=(y+.5f-cy)/rad,d=dx*dx+dy*dy;if(d>=1)continue;float foreground=mask(m,mw,mh,(x+.5f)/w,(y+.5f)/h);float a=clamp((.28f-foreground)/.18f)*clamp((1-d)*8f)*(.38f+strength*.003f);int c=row[x-left];row[x-left]=0xff000000|(channel(Math.round(((c>>>16)&255)*(1-a)+v[3]*a))<<16)|(channel(Math.round(((c>>>8)&255)*(1-a)+v[4]*a))<<8)|channel(Math.round((c&255)*(1-a)+v[5]*a));}out.setPixels(row,0,row.length,left,y,row.length,1);}
  }
 }
}
