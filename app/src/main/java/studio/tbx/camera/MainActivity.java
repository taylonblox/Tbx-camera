package studio.tbx.camera;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.core.content.ContextCompat;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.video.*;
import androidx.camera.view.PreviewView;
import androidx.exifinterface.media.ExifInterface;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.segmentation.*;
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions;
import java.io.*;
import java.nio.*;
import java.util.concurrent.*;

public class MainActivity extends ComponentActivity {
  private PreviewView preview; private TextView status, blurText;
  private Button shutter, flip, modePhoto, modePortrait, modeVideo, quality;
  private SeekBar blurBar; private Switch lights;
  private ProcessCameraProvider provider; private androidx.camera.core.Camera camera;
  private ImageCapture photo; private VideoCapture<Recorder> video;
  private Recording recording; private boolean busy=false, front=false, hd=true;
  private volatile boolean protect=true; private volatile long generation=0;
  private int mode=0, blur=65, exposure=0;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final ExecutorService analysisWorker=Executors.newSingleThreadExecutor();
  private Segmenter segmenter;
  private long lastSample=0; private Uri lastMedia;
  private static final int BLUE=0xff397de9, DARK=0xff11151e;

  @Override public void onCreate(Bundle saved) {
    super.onCreate(saved);
    getWindow().setStatusBarColor(DARK); getWindow().setNavigationBarColor(DARK);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    segmenter=Segmentation.getClient(new SelfieSegmenterOptions.Builder()
      .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).enableRawSizeMask().build());
    LinearLayout root=new LinearLayout(this); root.setOrientation(1); root.setBackgroundColor(DARK);
    root.setPadding(dp(10),dp(12),dp(10),dp(12));
    if (Build.VERSION.SDK_INT>=35) root.setOnApplyWindowInsetsListener((v,i)->{
      android.graphics.Insets bars=i.getInsets(WindowInsets.Type.systemBars());
      v.setPadding(dp(10),bars.top+dp(8),dp(10),bars.bottom+dp(8)); return i;
    });
    TextView title=label("TBX CAMERA   /   TBX STUDIO",19); root.addView(title);
    status=label("Iniciando câmera…",13); root.addView(status);
    preview=new PreviewView(this); preview.setImplementationMode(PreviewView.ImplementationMode.PERFORMANCE);
    preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
    root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
    preview.setOnTouchListener((v,event)->{
      if(event.getAction()==MotionEvent.ACTION_UP && camera!=null){
        MeteringPoint point=preview.getMeteringPointFactory().createPoint(event.getX(),event.getY());
        camera.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(point).setAutoCancelDuration(3,TimeUnit.SECONDS).build());
        v.performClick();
      } return true;
    });
    lights=new Switch(this); lights.setText("Proteção de luzes"); lights.setTextColor(-1); lights.setChecked(true);
    lights.setOnCheckedChangeListener((b,c)->{protect=c;if(!c&&camera!=null) {exposure=0;camera.getCameraControl().setExposureCompensationIndex(0);}});
    root.addView(lights);
    blurText=label("Desfoque do retrato: 65%",13); root.addView(blurText);
    blurBar=new SeekBar(this); blurBar.setMax(100); blurBar.setProgress(65);
    blurBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
      public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
      public void onProgressChanged(SeekBar s,int p,boolean u){blur=p;blurText.setText("Desfoque do retrato: "+p+"%");}
    }); root.addView(blurBar);
    LinearLayout modes=new LinearLayout(this);
    modePhoto=button("Foto",()->selectMode(0)); modePortrait=button("Retrato",()->selectMode(1)); modeVideo=button("Vídeo",()->selectMode(2));
    add(modes,modePhoto);add(modes,modePortrait);add(modes,modeVideo);root.addView(modes);
    LinearLayout controls=new LinearLayout(this);
    flip=button("Virar",()->{if(recording==null&&!busy){front=!front;bind();}});
    shutter=button("Capturar",()->{if(mode==2)toggleVideo();else capture();});
    quality=button("1080p",()->{if(recording==null&&!busy){hd=!hd;quality.setText(hd?"1080p":"720p");if(mode==2)bind();}});
    add(controls,flip);add(controls,shutter);add(controls,quality);root.addView(controls);
    root.addView(button("Abrir última captura",()->{
      if(lastMedia==null){say("Nenhuma captura nesta sessão.");return;}
      try{Intent i=new Intent(Intent.ACTION_VIEW,lastMedia);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(i);}catch(Exception e){say("Abra a galeria do aparelho.");}
    }));
    setContentView(root); updateButtons();
    if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)
      requestPermissions(new String[]{Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO},1);
    else startCamera();
  }
  int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
  TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextColor(-1);t.setTextSize(size);t.setPadding(0,dp(5),0,dp(5));return t;}
  Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(-1);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff273344));b.setOnClickListener(v->r.run());return b;}
  void add(LinearLayout l,Button b){l.addView(b,new LinearLayout.LayoutParams(0,dp(52),1));}
  void say(String s){status.setText(s);}
  void updateButtons(){
    modePhoto.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mode==0?BLUE:0xff273344));
    modePortrait.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mode==1?BLUE:0xff273344));
    modeVideo.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mode==2?BLUE:0xff273344));
    blurBar.setVisibility(mode==1?View.VISIBLE:View.GONE);blurText.setVisibility(mode==1?View.VISIBLE:View.GONE);
    quality.setVisibility(mode==2?View.VISIBLE:View.GONE);
    shutter.setText(mode==2?(recording==null?"Gravar":"Parar"):"Capturar");
    shutter.setBackgroundTintList(android.content.res.ColorStateList.valueOf(mode==2?0xffc53c48:BLUE));
  }
  void selectMode(int m){if(recording!=null||busy||mode==m)return;mode=m;updateButtons();bind();}
  @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);
    if(r==1&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera();
    else if(r==1)say("Permissão da câmera necessária.");
  }
  void startCamera(){var f=ProcessCameraProvider.getInstance(this);f.addListener(()->{try{provider=f.get();bind();}catch(Exception e){say("Câmera indisponível: "+e.getMessage());}},ContextCompat.getMainExecutor(this));}
  void bind(){
    if(provider==null)return;generation++;long token=generation;exposure=0;lastSample=0;
    provider.unbindAll(); camera=null;photo=null;video=null;
    CameraSelector sel=front?CameraSelector.DEFAULT_FRONT_CAMERA:CameraSelector.DEFAULT_BACK_CAMERA;
    Preview p=new Preview.Builder().build(); p.setSurfaceProvider(preview.getSurfaceProvider());
    ImageAnalysis a=new ImageAnalysis.Builder().setTargetResolution(new Size(320,240)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
    a.setAnalyzer(analysisWorker,frame->analyze(frame,token));
    try{
      if(mode==2){
        Recorder rec=new Recorder.Builder().setQualitySelector(QualitySelector.from(hd?Quality.FHD:Quality.HD,FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))).build();
        VideoCapture.Builder<Recorder> vb=new VideoCapture.Builder<>(rec).setTargetFrameRate(new Range<>(30,30));
        try{if(Recorder.getVideoCapabilities(provider.getCameraInfo(sel)).isStabilizationSupported())vb.setVideoStabilizationEnabled(true);}catch(Exception ignored){}
        video=vb.build();
        try{camera=provider.bindToLifecycle(this,sel,p,video,a);say("Vídeo • 30 FPS desejados • proteção adaptativa");}
        catch(Exception e){provider.unbindAll();camera=provider.bindToLifecycle(this,sel,p,video);say("Vídeo • análise de luz indisponível neste modo");}
      }else{
        photo=new ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build();
        try{camera=provider.bindToLifecycle(this,sel,p,photo,a);say(mode==1?"Retrato • desfoque aplicado ao salvar":"Foto • proteção adaptativa de luzes");}
        catch(Exception e){provider.unbindAll();camera=provider.bindToLifecycle(this,sel,p,photo);say("Foto • análise de luz indisponível");}
      }
    }catch(Exception e){say("Falha ao abrir a câmera: "+e.getMessage());}
  }
  void analyze(ImageProxy frame,long token){
    try{
      long now=SystemClock.elapsedRealtime();if(!protect||now-lastSample<350)return;lastSample=now;
      ImageProxy.PlaneProxy y=frame.getPlanes()[0];ByteBuffer b=y.getBuffer();int row=y.getRowStride(),pix=y.getPixelStride();
      int hot=0,bright=0,total=0;long sum=0;
      for(int j=0;j<frame.getHeight();j+=5)for(int i=0;i<frame.getWidth();i+=5){
        int offset=j*row+i*pix;if(offset>=b.limit())continue;int v=b.get(offset)&255;sum+=v;total++;if(v>239)hot++;if(v>219)bright++;
      }
      if(total==0)return;double clipped=(double)hot/total, luminous=(double)bright/total,mean=(double)sum/total;
      int delta=(clipped>.012||luminous>.06)?-1:(clipped<.003&&luminous<.02?1:0);
      if(mean<45&&clipped<.025)delta=1;final int change=delta;
      runOnUiThread(()->{
        if(camera==null||!protect||token!=generation)return;
        ExposureState state=camera.getCameraInfo().getExposureState();if(!state.isExposureCompensationSupported())return;
        Range<Integer> range=state.getExposureCompensationRange();
        double step=state.getExposureCompensationStep().doubleValue();int cap=step>0?(int)Math.ceil(2.0/step):3;
        int next=Math.max(Math.max(range.getLower(),-cap),Math.min(0,exposure+change));
        if(next!=exposure){exposure=next;camera.getCameraControl().setExposureCompensationIndex(next);}
      });
    }catch(Exception ignored){}finally{frame.close();}
  }
  ContentValues media(String extension,String mime,String folder){
    ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,"TBX_"+System.currentTimeMillis()+extension);
    v.put(MediaStore.MediaColumns.MIME_TYPE,mime);v.put(MediaStore.MediaColumns.RELATIVE_PATH,folder+"/TBX Camera");return v;
  }
  void capture(){
    if(photo==null||busy)return;busy=true;shutter.setEnabled(false);say("Capturando…");
    int strength=mode==1?blur:0;
    if(strength==0){
      ImageCapture.OutputFileOptions opts=new ImageCapture.OutputFileOptions.Builder(getContentResolver(),MediaStore.Images.Media.EXTERNAL_CONTENT_URI,media(".jpg","image/jpeg",Environment.DIRECTORY_PICTURES)).build();
      photo.takePicture(opts,ContextCompat.getMainExecutor(this),new ImageCapture.OnImageSavedCallback(){
        public void onImageSaved(ImageCapture.OutputFileResults r){lastMedia=r.getSavedUri();finishPhoto("Foto salva na galeria.");}
        public void onError(ImageCaptureException e){finishPhoto("Falha: "+e.getMessage());}
      });return;
    }
    File file=new File(getCacheDir(),"portrait_"+System.nanoTime()+".jpg");
    photo.takePicture(new ImageCapture.OutputFileOptions.Builder(file).build(),worker,new ImageCapture.OnImageSavedCallback(){
      public void onError(ImageCaptureException e){file.delete();runOnUiThread(()->finishPhoto("Falha: "+e.getMessage()));}
      public void onImageSaved(ImageCapture.OutputFileResults r){processPortrait(file,strength);}
    });
  }
  void finishPhoto(String s){busy=false;shutter.setEnabled(true);say(s);}
  void processPortrait(File file,int strength){
    Bitmap source=null;
    try{
      BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getPath(),opts);
      opts.inSampleSize=1;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>2600)opts.inSampleSize*=2;
      opts.inJustDecodeBounds=false;source=BitmapFactory.decodeFile(file.getPath(),opts);
      if(source==null)throw new IOException("Imagem inválida");
      ExifInterface exif=new ExifInterface(file);int rotation=exif.getRotationDegrees();Matrix m=new Matrix();
      if(exif.isFlipped())m.postScale(-1,1);m.postRotate(rotation);
      if(!m.isIdentity()){Bitmap corrected=Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),m,true);if(corrected!=source)source.recycle();source=corrected;}
      final Bitmap original=source;
      float scale=Math.min(1f,384f/Math.max(original.getWidth(),original.getHeight()));
      Bitmap small=Bitmap.createScaledBitmap(original,Math.max(1,Math.round(original.getWidth()*scale)),Math.max(1,Math.round(original.getHeight()*scale)),true);
      segmenter.process(InputImage.fromBitmap(small,0))
        .addOnSuccessListener(worker,mask->{
          Bitmap result=null;
          try{result=compose(original,mask,strength);lastMedia=saveBitmap(result);runOnUiThread(()->finishPhoto("Retrato salvo na galeria."));}
          catch(Exception e){fallback(file,"Falha no efeito; foto original salva.");}
          finally{if(result!=null)result.recycle();if(small!=original)small.recycle();original.recycle();file.delete();}
        }).addOnFailureListener(worker,e->{fallback(file,"Segmentação indisponível; foto original salva.");if(small!=original)small.recycle();original.recycle();file.delete();});
    }catch(Exception e){if(source!=null)source.recycle();fallback(file,"Falha no efeito; foto original salva.");file.delete();}
  }
  Bitmap compose(Bitmap original,SegmentationMask mask,int strength){
    int w=original.getWidth(),h=original.getHeight(),mw=mask.getWidth(),mh=mask.getHeight();
    int[] colors=new int[mw*mh];FloatBuffer confidence=mask.getBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer();
    for(int i=0;i<colors.length;i++){float v=confidence.get();int a=(int)(255*Math.max(0,Math.min(1,(v-.25f)/.55f)));colors[i]=(a<<24)|0xffffff;}
    Bitmap smallMask=Bitmap.createBitmap(colors,mw,mh,Bitmap.Config.ARGB_8888);
    int bw=Math.max(12,Math.round(w/(3f+strength*.32f))),bh=Math.max(12,Math.round(h/(3f+strength*.32f)));
    Bitmap low=Bitmap.createScaledBitmap(original,bw,bh,true);
    Bitmap background=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(background);
    Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);Rect dest=new Rect(0,0,w,h);
    canvas.drawBitmap(low,null,dest,paint);
    int layer=canvas.saveLayer(0,0,w,h,null);canvas.drawBitmap(original,0,0,paint);
    paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));canvas.drawBitmap(smallMask,null,dest,paint);
    paint.setXfermode(null);canvas.restoreToCount(layer);low.recycle();smallMask.recycle();return background;
  }
  Uri saveBitmap(Bitmap bitmap)throws IOException{
    ContentValues v=media(".jpg","image/jpeg",Environment.DIRECTORY_PICTURES);v.put(MediaStore.MediaColumns.IS_PENDING,1);
    Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);if(uri==null)throw new IOException();
    try(OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null||!bitmap.compress(Bitmap.CompressFormat.JPEG,95,out))throw new IOException();}
    catch(Exception e){getContentResolver().delete(uri,null,null);throw new IOException(e);}
    v.clear();v.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(uri,v,null,null);return uri;
  }
  void fallback(File file,String msg){
    try{
      ContentValues v=media(".jpg","image/jpeg",Environment.DIRECTORY_PICTURES);v.put(MediaStore.MediaColumns.IS_PENDING,1);
      Uri uri=getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);
      if(uri==null)throw new IOException();
      try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(uri)){if(out==null)throw new IOException();byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
      catch(Exception e){getContentResolver().delete(uri,null,null);throw e;}
      v.clear();v.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(uri,v,null,null);lastMedia=uri;runOnUiThread(()->finishPhoto(msg));
    }catch(Exception e){runOnUiThread(()->finishPhoto("Não foi possível salvar a foto."));}
  }
  void toggleVideo(){
    if(recording!=null){recording.stop();shutter.setEnabled(false);say("Finalizando…");return;}
    if(video==null)return;
    MediaStoreOutputOptions options=new MediaStoreOutputOptions.Builder(getContentResolver(),MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
       .setContentValues(media(".mp4","video/mp4",Environment.DIRECTORY_MOVIES)).build();
    try{
      PendingRecording pending=video.getOutput().prepareRecording(this,options);
      boolean audio=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;
      if(audio)pending=pending.withAudioEnabled();
      recording=pending.start(ContextCompat.getMainExecutor(this),event->{
        if(event instanceof VideoRecordEvent.Start){say(audio?"Gravando com áudio…":"Gravando sem áudio…");}
        if(event instanceof VideoRecordEvent.Finalize){VideoRecordEvent.Finalize f=(VideoRecordEvent.Finalize)event;recording=null;shutter.setEnabled(true);updateButtons();if(!f.hasError()){lastMedia=f.getOutputResults().getOutputUri();say("Vídeo salvo na galeria.");}else say("Erro na gravação: "+f.getError());}
      });updateButtons();
    }catch(Exception e){say("Não foi possível gravar: "+e.getMessage());}
  }
  @Override protected void onStop(){if(recording!=null)recording.stop();super.onStop();}
  @Override protected void onDestroy(){if(provider!=null)provider.unbindAll();if(segmenter!=null)segmenter.close();analysisWorker.shutdown();worker.shutdown();super.onDestroy();}
}
