package studio.tbx.camera;
import android.graphics.*;
import android.view.View;
import androidx.annotation.RequiresApi;
/** Applies preview-only effects to the live texture, not a succession of captured frames. */
@RequiresApi(33)
final class TBXLivePreview {
 private final View target;private final RuntimeShader shader;private final Bitmap blank;
 private static final String SOURCE=
 "uniform shader image; uniform shader matte; uniform float lift; uniform float radius; uniform float2 viewSize;"+
 "half4 sampleAt(float2 p){return image.eval(clamp(p,float2(0.5),max(float2(0.5),viewSize-float2(0.5))));}"+
 "half4 main(float2 p){half4 c=sampleAt(p); if(radius>0.1){float fg=smoothstep(0.20,0.78,float(matte.eval(p).r));"+
 "if(fg<0.995){float r=radius;half4 sum=c;float total=1.0;"+
 "for(int i=0;i<8;i++){float a=float(i)*0.785398;float2 q=p+float2(cos(a),sin(a))*r;"+
 "float keep=1.0-smoothstep(0.25,0.65,float(matte.eval(q).r));sum+=sampleAt(q)*half(keep);total+=keep;}"+
 "c=mix(sum/half(total),c,half(fg));}}"+
 "float3 rgb=float3(c.rgb);float y=dot(rgb,float3(0.2109375,0.71484375,0.07421875));"+
 "float peak=max(rgb.r,max(rgb.g,rgb.b));float f=max(0.0,1.0-y/0.88);float black=min(1.0,y/0.035);"+
 "float head=clamp((0.96-peak)/0.27,0.0,1.0);float add=0.77*lift*sqrt(max(0.0,y))*f*black*head;"+
 "return half4(half3(clamp(rgb+float3(add),0.0,1.0)),c.a);}";
 TBXLivePreview(View target){this.target=target;shader=new RuntimeShader(SOURCE);blank=Bitmap.createBitmap(1,1,Bitmap.Config.ARGB_8888);blank.eraseColor(Color.WHITE);}
 void update(int lift,int blur,Bitmap mask,int aw,int ah){int w=target.getWidth(),h=target.getHeight();if(w<=0||h<=0)return;
  if(lift<=0&&(blur<=0||mask==null)){target.setRenderEffect(null);return;}
  Bitmap bm=mask==null?blank:mask;BitmapShader ms=new BitmapShader(bm,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);ms.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
  if(mask!=null&&aw>0&&ah>0){float scale=Math.max(w/(float)aw,h/(float)ah);float iw=aw*scale,ih=ah*scale;Matrix m=new Matrix();m.setScale(iw/bm.getWidth(),ih/bm.getHeight());m.postTranslate((w-iw)*.5f,(h-ih)*.5f);ms.setLocalMatrix(m);}
  shader.setInputShader("matte",ms);shader.setFloatUniform("viewSize",(float)w,(float)h);shader.setFloatUniform("lift",Math.max(0,Math.min(100,lift))/100f);
  shader.setFloatUniform("radius",mask==null?0:Math.min(w,h)*(.004f+.036f*blur/100f));target.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader,"image"));
 }
}
