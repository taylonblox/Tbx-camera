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
import android.graphics.drawable.GradientDrawable;
import android.app.AlertDialog;
import android.media.MediaMetadataRetriever;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.database.Cursor;
import android.app.Dialog;
import android.widget.MediaController;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;
import androidx.media3.common.MediaItem;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.SingleColorLut;
import androidx.media3.common.Effect;
import androidx.media3.transformer.*;
import com.google.common.collect.ImmutableList;
import java.util.Collections;
import java.util.Set;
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

@androidx.media3.common.util.UnstableApi
public class MainActivity extends ComponentActivity {
  private PreviewView preview; private TextView status, blurText;
  private Button shutter, flip, modePhoto, modePortrait, modeVideo, quality, fpsBtn, focusLockBtn;private LinearLayout audioMeterPanel;
  private SeekBar blurBar; private Switch lights;
  private ProcessCameraProvider provider; private androidx.camera.core.Camera camera;
  private ImageCapture photo; private VideoCapture<Recorder> video;
  private Recording recording; private volatile boolean busy=false, front=false;private boolean hd=true;
  private volatile boolean protect=true; private volatile long generation=0;
  private volatile int mode=0;private int blur=80, exposure=0;
  private FrameLayout finder; private ImageView stickerView; private View border,grid;
  private Button flashBtn,pauseBtn,trimBtn,overlayBtn,nightBtn;
  private boolean flashOn=false,paused=false,night=false,gridOn=false,timer=false,finishing=false,exporting=false,focusLocked=false;
  private int flashColor=0xffffe6c6,power=70;
  private Bitmap sticker; private float sx=.5f,sy=.22f;
  private Uri lastVideo;private Transformer transformer;private Chronometer clock;
  private long started,pauseTime,pausedTotal;
  private int timerSeconds=0; private int videoFps=30; private CountDownTimer countdown;private TextView countdownText;
  private Button timerBtn,zoomBtn,torchBtn,lightBtn;private boolean torch=false,manualLight=false;
  private float manualEV=0f;private volatile int portraitStyle=1;
  private ToneGenerator tones;private boolean sounds=true;
  private ImageView portraitPreview;private Segmenter previewSegmenter;
  private final AtomicBoolean previewWorking=new AtomicBoolean(false);
  private volatile long lastPortrait=0;private volatile int blurStrength=80;
  private final ExecutorService galleryWorker=Executors.newSingleThreadExecutor();
  private final android.util.LruCache<String,Bitmap> thumbs=new android.util.LruCache<>(36);
  private float smoothedEV=0;private long lastEV=0;
  private boolean previewReady=false;
  private volatile boolean livePortrait=true;private volatile int shadowLift=75;
  
  private volatile int captureLift=75;private Button shadowBtn;private Switch previewToggle;
  private LinearLayout portraitTools,editTools;private Button bokehBtn;private volatile boolean circleBokeh=true,studioLight=false;private volatile int cinema=0;private ImageView galleryThumb;
  private final ExecutorService worker=Executors.newSingleThreadExecutor();
  private final ExecutorService analysisWorker=Executors.newSingleThreadExecutor();
  private Segmenter segmenter;
  private long lastSample=0; private Uri lastMedia;
  private static final int BLUE=0xff397de9, DARK=0xff11151e;

  @Override public void onCreate(Bundle saved){
    super.onCreate(saved);getWindow().setStatusBarColor(Color.BLACK);getWindow().setNavigationBarColor(Color.BLACK);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    segmenter=Segmentation.getClient(new SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE).build());
    previewSegmenter=Segmentation.getClient(new SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.STREAM_MODE).build());
    try{tones=new ToneGenerator(AudioManager.STREAM_SYSTEM,40);}catch(Exception ignored){}
    LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(Color.BLACK);
    if(Build.VERSION.SDK_INT>=35)root.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(0,b.top,0,b.bottom);return i;});
    LinearLayout header=new LinearLayout(this);header.setPadding(dp(16),dp(2),dp(12),0);header.setGravity(Gravity.CENTER_VERTICAL);TextView brand=label("TBX Camera",21);brand.setTypeface(null,android.graphics.Typeface.BOLD);header.addView(brand,new LinearLayout.LayoutParams(0,dp(37),1));Button settings=button("⚙",()->settingsDialog());settings.setTextSize(22);header.addView(settings,new LinearLayout.LayoutParams(dp(48),dp(37)));root.addView(header);
    LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);
    flashBtn=button("☀ Cor",()->flashDialog());quality=button("1080p",()->{if(canChange()){hd=!hd;quality.setText(hd?"1080p":"720p");if(mode==2)bind();}});fpsBtn=button("30 FPS",()->fpsDialog());
    nightBtn=button("☾",()->toggleNight());
    Button gb=button("▦",()->{gridOn=!gridOn;grid.setVisibility(gridOn?View.VISIBLE:View.GONE);});
    timerBtn=button("Timer",()->timerDialog());
    lights=new Switch(this);lights.setText("Luz");lights.setTextColor(-1);lights.setChecked(true);
    lights.setOnCheckedChangeListener((b,c)->{protect=c;manualLight=false;smoothedEV=0;if(camera!=null)applyEV(0);});
    torchBtn=button("⚡",()->toggleTorch());add(top,flashBtn);add(top,torchBtn);add(top,quality);add(top,fpsBtn);add(top,nightBtn);add(top,gb);add(top,timerBtn);root.addView(top);
    finder=new FrameLayout(this);preview=new PreviewView(this);preview.setImplementationMode(Build.VERSION.SDK_INT>=33?PreviewView.ImplementationMode.COMPATIBLE:PreviewView.ImplementationMode.PERFORMANCE);preview.setScaleType(PreviewView.ScaleType.FILL_CENTER);
    finder.addView(preview,new FrameLayout.LayoutParams(-1,-1));
    portraitPreview=new ImageView(this);portraitPreview.setScaleType(ImageView.ScaleType.CENTER_CROP);portraitPreview.setVisibility(View.GONE);finder.addView(portraitPreview,new FrameLayout.LayoutParams(-1,-1));
    grid=new View(this){Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);protected void onDraw(Canvas c){p.setColor(0x88ffffff);p.setStrokeWidth(dp(1));for(int i=1;i<3;i++){c.drawLine(getWidth()*i/3f,0,getWidth()*i/3f,getHeight(),p);c.drawLine(0,getHeight()*i/3f,getWidth(),getHeight()*i/3f,p);}}};
    grid.setVisibility(View.GONE);finder.addView(grid,new FrameLayout.LayoutParams(-1,-1));
    stickerView=new ImageView(this);stickerView.setScaleType(ImageView.ScaleType.FIT_CENTER);stickerView.setVisibility(View.GONE);finder.addView(stickerView,new FrameLayout.LayoutParams(dp(150),dp(90)));
    stickerView.setOnTouchListener((v,e)->{if(!canChange())return true;if(e.getAction()==MotionEvent.ACTION_MOVE||e.getAction()==MotionEvent.ACTION_DOWN){int[] loc=new int[2];finder.getLocationOnScreen(loc);sx=Math.max(.22f,Math.min(.78f,(e.getRawX()-loc[0])/Math.max(1,finder.getWidth())));sy=Math.max(.15f,Math.min(.85f,(e.getRawY()-loc[1])/Math.max(1,finder.getHeight())));positionSticker();}return true;});
    finder.addOnLayoutChangeListener((v,l,t,rr,b,ol,ot,orr,ob)->{if(rr-l!=orr-ol||b-t!=ob-ot)positionSticker();});
    border=new View(this);border.setVisibility(View.GONE);finder.addView(border,new FrameLayout.LayoutParams(-1,-1));
    clock=new Chronometer(this);clock.setTextColor(-1);clock.setGravity(Gravity.CENTER);clock.setBackground(round(0xbbbd2438,20));clock.setVisibility(View.GONE);
    FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(dp(100),dp(34),Gravity.TOP|Gravity.CENTER_HORIZONTAL);cp.topMargin=dp(12);finder.addView(clock,cp);
    countdownText=label("",64);countdownText.setGravity(Gravity.CENTER);countdownText.setShadowLayer(8,0,2,Color.BLACK);countdownText.setVisibility(View.GONE);finder.addView(countdownText,new FrameLayout.LayoutParams(-1,-1));
    root.addView(finder,new LinearLayout.LayoutParams(-1,0,1));
    ScaleGestureDetector zoom=new ScaleGestureDetector(this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){public boolean onScale(ScaleGestureDetector d){if(camera!=null&&camera.getCameraInfo().getZoomState().getValue()!=null){ZoomState z=camera.getCameraInfo().getZoomState().getValue();setZoom(z.getZoomRatio()*d.getScaleFactor());}return true;}});
    preview.setOnTouchListener((v,e)->{zoom.onTouchEvent(e);if(e.getAction()==MotionEvent.ACTION_UP&&!zoom.isInProgress()&&camera!=null&&!focusLocked){MeteringPoint p=preview.getMeteringPointFactory().createPoint(e.getX(),e.getY());camera.getCameraControl().startFocusAndMetering(new FocusMeteringAction.Builder(p).setAutoCancelDuration(3,TimeUnit.SECONDS).build());v.performClick();}return true;});
    status=label("Iniciando câmera…",11);status.setGravity(Gravity.CENTER);status.setPadding(0,0,0,0);root.addView(status);audioMeterPanel=createAudioMeterPanel();root.addView(audioMeterPanel,new LinearLayout.LayoutParams(-1,dp(60)));
    blurText=label("Desfoque • 80%",13);blurText.setGravity(Gravity.CENTER);root.addView(blurText);
    blurBar=newSlider();blurBar.setMax(100);blurBar.setProgress(80);blurBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int p,boolean u){blur=p;blurStrength=p;blurText.setText("Desfoque • "+p+"%");if(p==0)hidePortrait();}});root.addView(blurBar);
    previewToggle=new Switch(this);previewToggle.setText("Prévia do retrato");previewToggle.setTextColor(-1);previewToggle.setTextSize(12);previewToggle.setPadding(dp(8),0,dp(8),0);previewToggle.setBackground(round(0xff1a1a1a,16));previewToggle.setChecked(livePortrait);previewToggle.setOnCheckedChangeListener((v,on)->{livePortrait=on;if(!on)hidePortrait();say(on?"Prévia do retrato ligada":"Prévia do retrato desligada");});previewToggle.setVisibility(View.GONE);
    LinearLayout adjustments=new LinearLayout(this);zoomBtn=button("1×",()->zoomDialog());lightBtn=button("◐ Luz",()->lightDialog());shadowBtn=button("HDR",()->shadowDialog());focusLockBtn=button("⌖ AF/AE",()->toggleFocusLock());add(adjustments,zoomBtn);add(adjustments,lightBtn);add(adjustments,shadowBtn);add(adjustments,focusLockBtn);add(adjustments,button("＋ Foto",()->chooseSticker()));root.addView(adjustments);
    HorizontalScrollView rail=new HorizontalScrollView(this);rail.setHorizontalScrollBarEnabled(false);
    portraitTools=new LinearLayout(this);portraitTools.setPadding(dp(7),0,dp(7),0);
    portraitTools.addView(previewToggle,new LinearLayout.LayoutParams(dp(154),dp(56)));
    bokehBtn=chip("◉\nBokeh",()->bokehDialog());portraitTools.addView(bokehBtn);
    portraitTools.addView(chip("☀\nEstúdio",()->studioDialog()));portraitTools.addView(chip("▱\nDesfoque",()->depthDialog()));portraitTools.addView(chip("▣\nCinema",()->cinemaDialog()));portraitTools.addView(chip("HDR\nTBX Light",()->shadowDialog()));portraitTools.addView(chip("☾\nNoite",()->toggleNight()));
    rail.addView(portraitTools);FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(-1,dp(64),Gravity.BOTTOM);finder.addView(rail,rp);
    editTools=new LinearLayout(this);overlayBtn=button("＋ Foto",()->chooseSticker());pauseBtn=button("Ⅱ Pausar",()->pauseVideo());trimBtn=button("✂ Cortar",()->trimDialog());add(editTools,overlayBtn);add(editTools,pauseBtn);add(editTools,trimBtn);root.addView(editTools);
    LinearLayout modes=new LinearLayout(this);modePhoto=button("FOTO",()->selectMode(0));modePortrait=button("RETRATO",()->selectMode(1));modeVideo=button("VÍDEO",()->selectMode(2));add(modes,modePortrait);add(modes,modePhoto);add(modes,modeVideo);root.addView(modes);
    LinearLayout controls=new LinearLayout(this);controls.setGravity(Gravity.CENTER);controls.setPadding(dp(14),dp(3),dp(14),dp(8));
    galleryThumb=new ImageView(this);galleryThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);galleryThumb.setImageResource(android.R.drawable.ic_menu_gallery);galleryThumb.setBackground(round(0xff242424,13));galleryThumb.setClipToOutline(true);galleryThumb.setContentDescription("Galeria");galleryThumb.setOnClickListener(v->openGallery());shutter=button("",()->trigger());flip=button("↻",()->{if(canChange()){front=!front;updateFlash();bind();updateButtons();}});
    controls.setGravity(Gravity.CENTER);controls.addView(galleryThumb,new LinearLayout.LayoutParams(dp(54),dp(54)));LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(dp(78),dp(78));sp.setMargins(dp(40),0,dp(40),0);controls.addView(shutter,sp);flip.setTextSize(28);controls.addView(flip,new LinearLayout.LayoutParams(dp(54),dp(54)));root.addView(controls);
    setContentView(root);updateButtons();refreshThumbnail();
    if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA,Manifest.permission.RECORD_AUDIO},1);else startCamera();
  }
  SeekBar newSlider(){SeekBar bar=new SeekBar(this);bar.setPadding(dp(16),dp(12),dp(16),dp(12));
    GradientDrawable base=round(0xff33434e,20);base.setSize(dp(200),dp(7));
    GradientDrawable active=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff2acfa5,0xff8ee9c8});active.setCornerRadius(dp(20));active.setSize(dp(200),dp(7));
    android.graphics.drawable.ClipDrawable fill=new android.graphics.drawable.ClipDrawable(active,Gravity.LEFT,android.graphics.drawable.ClipDrawable.HORIZONTAL);
    android.graphics.drawable.LayerDrawable track=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base,fill});track.setId(0,android.R.id.background);track.setId(1,android.R.id.progress);track.setLayerGravity(0,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);track.setLayerHeight(0,dp(7));track.setLayerGravity(1,Gravity.CENTER_VERTICAL|Gravity.FILL_HORIZONTAL);track.setLayerHeight(1,dp(7));bar.setProgressDrawable(track);
    GradientDrawable thumb=round(0xffb2f5d9,50);thumb.setSize(dp(24),dp(24));thumb.setStroke(dp(3),0xff123c36);bar.setThumb(thumb);bar.setSplitTrack(false);bar.setMinHeight(dp(46));return bar;}
  void showPanel(String title,LinearLayout content,String action,Runnable done){
    Dialog d=new Dialog(this);LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(18),dp(16),dp(18),dp(15));panel.setBackground(round(0xff111b22,26));
    View handle=new View(this);handle.setBackground(round(0xff65988a,6));LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(dp(42),dp(4));hp.gravity=Gravity.CENTER;hp.bottomMargin=dp(12);panel.addView(handle,hp);
    TextView t=label(title,21);t.setTypeface(null,android.graphics.Typeface.BOLD);panel.addView(t);
    ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.addView(content);panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
    Button finish=button(action,()->{if(done!=null)done.run();d.dismiss();});finish.setBackground(round(0xffb2f5d9,24));finish.setTextColor(0xff102820);finish.setTextSize(15);panel.addView(finish,new LinearLayout.LayoutParams(-1,dp(48)));d.setContentView(panel);d.show();
    Window win=d.getWindow();if(win!=null){win.setBackgroundDrawableResource(android.R.color.transparent);win.setGravity(Gravity.BOTTOM);win.setLayout(-1,-2);win.setDimAmount(.12f);}
  }
  Button chip(String title,Runnable action){Button b=button(title,action);b.setTextSize(11);b.setBackground(round(0xdd262626,15));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(78),dp(56));lp.setMargins(dp(3),dp(4),dp(3),dp(4));b.setLayoutParams(lp);return b;}
  void settingsDialog(){if(!canChange())return;String[] opts={"Prévia do desfoque: "+(livePortrait?"ligada":"desligada"),"Sobrepor imagem","Estilo original","Temporizador","Sons: "+(sounds?"ligados":"desligados")};new AlertDialog.Builder(this).setTitle("Configurações da câmera").setItems(opts,(d,n)->{if(n==0){livePortrait=!livePortrait;previewToggle.setChecked(livePortrait);if(!livePortrait)hidePortrait();}else if(n==1)chooseSticker();else if(n==2)styleDialog();else if(n==3)timerDialog();else sounds=!sounds;}).show();}
  void bokehDialog(){if(!canChange())return;new AlertDialog.Builder(this).setTitle("Formato das luzes do fundo").setSingleChoiceItems(new String[]{"Desfoque original","Bokeh circular"},circleBokeh?1:0,(d,n)->{circleBokeh=n==1;bokehBtn.setTextColor(circleBokeh?0xffffd36a:-1);d.dismiss();}).setNegativeButton("Fechar",null).show();}
  void depthDialog(){if(!canChange())return;LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),dp(8),dp(18),dp(8));TextView t=label("Intensidade: "+blur+"%",16);p.addView(t);SeekBar bar=newSlider();bar.setMax(100);bar.setProgress(blur);p.addView(bar);bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int v,boolean u){blurBar.setProgress(v);t.setText("Intensidade: "+v+"%");}});showPanel("Desfoque do fundo",p,"Concluir",null);}
  void studioDialog(){if(!canChange())return;new AlertDialog.Builder(this).setTitle("Luz de estúdio • foto salva").setSingleChoiceItems(new String[]{"Desligada","Preenchimento suave"},studioLight?1:0,(d,n)->{studioLight=n==1;d.dismiss();}).setNegativeButton("Fechar",null).show();}
  void cinemaDialog(){if(!canChange())return;new AlertDialog.Builder(this).setTitle("Cinema • foto salva").setSingleChoiceItems(new String[]{"Original","Quente","Frio","Filme suave"},cinema,(d,n)->{cinema=n;d.dismiss();}).setNegativeButton("Fechar",null).show();}
  void refreshThumbnail(){if(galleryThumb==null)return;galleryWorker.execute(()->{try{Uri u=lastMedia;if(u==null){ArrayList<GalleryEntry> entries=new ArrayList<>();readGallery(entries,false);readGallery(entries,true);entries.sort((a,b)->Long.compare(b.time,a.time));if(!entries.isEmpty())u=entries.get(0).uri;}if(u!=null){Bitmap b=getContentResolver().loadThumbnail(u,new Size(128,128),null);runOnUiThread(()->{if(!isDestroyed())galleryThumb.setImageBitmap(b);});}}catch(Exception ignored){}});}
  boolean canChange(){return recording==null&&!busy&&!exporting&&countdown==null;}
  GradientDrawable round(int c,int r){GradientDrawable d=new GradientDrawable();d.setColor(c);d.setCornerRadius(dp(r));return d;}
  void tone(int t){if(sounds&&tones!=null)try{tones.startTone(t,90);}catch(Exception ignored){}}
  void timerDialog(){if(!canChange())return;LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),dp(12),dp(18),dp(12));TextView t=label(timerSeconds==0?"Desligado":timerSeconds+" segundos",20);p.addView(t);SeekBar b=newSlider();b.setMax(60);b.setProgress(timerSeconds);p.addView(b);b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int n,boolean u){t.setText(n==0?"Desligado":n+" segundos");}});
    showPanel("Temporizador • foto e vídeo",p,"Aplicar",()->{timerSeconds=b.getProgress();timerBtn.setText(timerSeconds==0?"Timer":timerSeconds+"s");});}
  void cancelCountdown(){if(countdown!=null){countdown.cancel();countdown=null;}countdownText.setVisibility(View.GONE);shutter.setEnabled(true);updateButtons();}
  void trigger(){if(countdown!=null){cancelCountdown();say("Temporizador cancelado.");return;}if(recording!=null){toggleVideo();return;}if(!canChange()||camera==null)return;if(timerSeconds==0){if(mode==2)toggleVideo();else capture();return;}
    countdownText.setText(""+timerSeconds);countdownText.setVisibility(View.VISIBLE);countdown=new CountDownTimer(timerSeconds*1000L,1000){public void onTick(long ms){int n=(int)((ms+999)/1000);countdownText.setText(""+n);if(n<=3)tone(ToneGenerator.TONE_PROP_BEEP);}public void onFinish(){countdown=null;countdownText.setVisibility(View.GONE);updateButtons();if(mode==2)toggleVideo();else capture();}};countdown.start();updateButtons();shutter.setText("×");}
  void setZoom(float requested){if(camera==null)return;ZoomState z=camera.getCameraInfo().getZoomState().getValue();if(z==null)return;float value=Math.max(z.getMinZoomRatio(),Math.min(z.getMaxZoomRatio(),requested));camera.getCameraControl().setZoomRatio(value);zoomBtn.setText(String.format(java.util.Locale.US,"%.1f× Zoom",value));}
  void zoomDialog(){if(camera==null)return;ZoomState z=camera.getCameraInfo().getZoomState().getValue();if(z==null)return;float min=z.getMinZoomRatio(),max=z.getMaxZoomRatio();LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),dp(12),dp(18),dp(12));TextView t=label(String.format(java.util.Locale.US,"%.1f× / %.1f×",z.getZoomRatio(),max),20);p.addView(t);SeekBar b=newSlider();b.setMax(100);b.setProgress(max>min?Math.round(100*(float)(Math.log(z.getZoomRatio()/min)/Math.log(max/min))):0);p.addView(b);b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int n,boolean u){if(!u)return;float v=(float)(min*Math.pow(max/min,n/100.0));setZoom(v);t.setText(String.format(java.util.Locale.US,"%.1f× / %.1f×",v,max));}});
    LinearLayout presets=new LinearLayout(this);for(float f:new float[]{1,2,3,5,10})if(f>=min&&f<=max){Button a=button(((int)f)+"×",()->{setZoom(f);b.setProgress(max>min?Math.round(100*(float)(Math.log(f/min)/Math.log(max/min))):0);t.setText(String.format(java.util.Locale.US,"%.1f× / %.1f×",f,max));});add(presets,a);}p.addView(presets);
    showPanel("Zoom da câmera",p,"Concluir",null);}
  void lightDialog(){LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(18),dp(12),dp(18),dp(12));Switch auto=new Switch(this);auto.setText("TBX Light • exposição adaptativa");auto.setChecked(protect&&!manualLight);p.addView(auto);TextView t=label(String.format(java.util.Locale.US,"Exposição manual: %+.1f EV",manualEV),14);p.addView(t);SeekBar b=newSlider();b.setMax(40);b.setProgress(Math.round((manualEV+2)*10));b.setEnabled(!auto.isChecked());p.addView(b);
    auto.setOnCheckedChangeListener((v,on)->{protect=on;manualLight=!on;b.setEnabled(!on);smoothedEV=0;applyEV(on?0:manualEV);});
    b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int n,boolean u){if(!u)return;manualEV=(n-20)/10f;manualLight=true;protect=false;t.setText(String.format(java.util.Locale.US,"Exposição manual: %+.1f EV",manualEV));applyEV(manualEV);}});
    showPanel("TBX Light • exposição",p,"Concluir",null);}
  void shadowDialog(){if(busy||exporting||recording!=null||countdown!=null)return;LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(4),dp(10),dp(4),dp(10));
    TextView t=label("Claridade do ambiente: "+shadowLift+"%",18);p.addView(t);
    TextView hint=label("Recupera sombras e tons médios, preservando lâmpadas. O vídeo corrigido é exportado após gravar.",13);p.addView(hint);
    TextView note=label("A recuperação de sombras é aplicada ao arquivo final. A prévia ao vivo permanece sem filtro para manter a câmera fluida.",13);p.addView(note);
    SeekBar b=newSlider();b.setMax(100);b.setProgress(shadowLift);p.addView(b);b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int n,boolean u){shadowLift=n;t.setText("Claridade do ambiente: "+n+"%");shadowBtn.setText("HDR "+n+"%");}});
    showPanel("TBX HDR • Claridade",p,"Concluir",null);}
  void styleDialog(){String[] options={"Natural","Luz suave","Contraste suave"};new AlertDialog.Builder(this).setTitle("Estilo do retrato").setSingleChoiceItems(options,portraitStyle,(d,n)->{portraitStyle=n;d.dismiss();}).setNeutralButton(sounds?"Desligar sons":"Ligar sons",(d,n)->sounds=!sounds).setNegativeButton("Fechar",null).show();}
  void toggleTorch(){if(front||camera==null||!camera.getCameraInfo().hasFlashUnit())return;torch=!torch;camera.getCameraControl().enableTorch(torch);torchBtn.setTextColor(torch?0xffffd36a:-1);}
  static class GalleryEntry{final Uri uri;final boolean video;final long time;GalleryEntry(Uri u,boolean v,long t){uri=u;video=v;time=t;}}
  void readGallery(ArrayList<GalleryEntry> list,boolean isVideo){Uri base=isVideo?MediaStore.Video.Media.EXTERNAL_CONTENT_URI:MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
    try(Cursor c=getContentResolver().query(base,new String[]{"_id","date_added"},"relative_path LIKE ? AND is_pending=0",new String[]{"%/TBX Camera/"},"date_added DESC")){if(c!=null)while(c.moveToNext()&&list.size()<300)list.add(new GalleryEntry(ContentUris.withAppendedId(base,c.getLong(0)),isVideo,c.getLong(1)));}catch(Exception ignored){}}
  void openGallery(){if(!canChange())return;ArrayList<GalleryEntry> entries=new ArrayList<>();Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
    LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setBackgroundColor(0xff101014);LinearLayout head=new LinearLayout(this);Button back=button("‹ Câmera",()->d.dismiss());head.addView(back,new LinearLayout.LayoutParams(dp(100),dp(54)));TextView title=label("Galeria TBX",20);title.setGravity(Gravity.CENTER_VERTICAL);head.addView(title,new LinearLayout.LayoutParams(0,dp(54),1));p.addView(head);
    TextView empty=label("Carregando…",15);empty.setGravity(Gravity.CENTER);p.addView(empty);
    GridView g=new GridView(this);g.setNumColumns(3);g.setHorizontalSpacing(dp(3));g.setVerticalSpacing(dp(3));p.addView(g,new LinearLayout.LayoutParams(-1,0,1));
    BaseAdapter adapter=new BaseAdapter(){public int getCount(){return entries.size();}public Object getItem(int i){return entries.get(i);}public long getItemId(int i){return i;}public View getView(int i,View old,android.view.ViewGroup parent){GalleryEntry e=entries.get(i);FrameLayout tile=new FrameLayout(MainActivity.this);tile.setLayoutParams(new AbsListView.LayoutParams(-1,dp(115)));ImageView im=new ImageView(MainActivity.this);im.setScaleType(ImageView.ScaleType.CENTER_CROP);im.setBackgroundColor(0xff252530);tile.addView(im,new FrameLayout.LayoutParams(-1,-1));if(e.video){TextView tag=label("▶",18);tag.setBackgroundColor(0x88000000);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(36),dp(32),Gravity.BOTTOM|Gravity.RIGHT);tile.addView(tag,lp);}String key=e.uri.toString();Bitmap cached=thumbs.get(key);if(cached!=null)im.setImageBitmap(cached);else galleryWorker.execute(()->{try{Bitmap b=getContentResolver().loadThumbnail(e.uri,new Size(240,240),null);thumbs.put(key,b);runOnUiThread(()->im.setImageBitmap(b));}catch(Exception ignored){}});return tile;}};
    g.setAdapter(adapter);g.setOnItemClickListener((a,v,i,id)->showMedia(entries.get(i)));d.setContentView(p);d.show();
    galleryWorker.execute(()->{ArrayList<GalleryEntry> result=new ArrayList<>();readGallery(result,false);readGallery(result,true);result.sort((a,b)->Long.compare(b.time,a.time));runOnUiThread(()->{if(!d.isShowing())return;entries.addAll(result);adapter.notifyDataSetChanged();empty.setText(entries.isEmpty()?"Nenhuma foto ou vídeo salvo ainda.":"");empty.setVisibility(entries.isEmpty()?View.VISIBLE:View.GONE);});});
  }
  void showMedia(GalleryEntry e){Dialog d=new Dialog(this,android.R.style.Theme_Material_NoActionBar);LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setBackgroundColor(Color.BLACK);LinearLayout h=new LinearLayout(this);add(h,button("‹ Galeria",()->d.dismiss()));add(h,button("Compartilhar",()->{Intent i=new Intent(Intent.ACTION_SEND);i.setType(e.video?"video/mp4":"image/jpeg");i.putExtra(Intent.EXTRA_STREAM,e.uri);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"Compartilhar"));}));p.addView(h);
    if(e.video){VideoView v=new VideoView(this);p.addView(v,new LinearLayout.LayoutParams(-1,0,1));MediaController mc=new MediaController(this);mc.setAnchorView(v);v.setMediaController(mc);v.setVideoURI(e.uri);v.setOnPreparedListener(m->v.start());d.setOnDismissListener(x->v.stopPlayback());}
    else{ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.FIT_CENTER);p.addView(im,new LinearLayout.LayoutParams(-1,0,1));galleryWorker.execute(()->{try{Bitmap b=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),e.uri),(dec,info,src)->{int w=info.getSize().getWidth(),hh=info.getSize().getHeight();float sc=Math.min(1f,2000f/Math.max(w,hh));dec.setTargetSize(Math.max(1,Math.round(w*sc)),Math.max(1,Math.round(hh*sc)));});runOnUiThread(()->{if(d.isShowing())im.setImageBitmap(b);});}catch(Exception ignored){}});}
    d.setContentView(p);d.show();}
  void flashDialog(){if(!front)return;LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(16),dp(8),dp(16),dp(8));
    Switch sw=new Switch(this);sw.setText("Luz contínua");sw.setChecked(flashOn);p.addView(sw);sw.setOnCheckedChangeListener((v,b)->{flashOn=b;updateFlash();});
    LinearLayout row=new LinearLayout(this);int[] cs={0xffffffff,0xffffe6c6,0xffffb8df,0xffc1d8ff,0xffd0baff,0xffb4ffe0};String[] names={"Branco","Quente","Rosa","Azul","Lilás","Verde"};
    for(int i=0;i<cs.length;i++){final int color=cs[i];Button b=new Button(this);b.setContentDescription(names[i]);b.setBackground(round(color,24));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);lp.setMargins(dp(3),0,dp(3),0);row.addView(b,lp);b.setOnClickListener(v->{flashColor=color;flashOn=true;sw.setChecked(true);updateFlash();});}p.addView(row);
    TextView t=label("Intensidade: "+power+"%",14);p.addView(t);SeekBar bar=newSlider();bar.setMax(100);bar.setProgress(power);p.addView(bar);bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int v,boolean u){power=v;t.setText("Intensidade: "+v+"%");updateFlash();}});showPanel("Flash colorido frontal",p,"Concluir",null);}
  void updateFlash(){boolean on=front&&flashOn&&power>0;border.setVisibility(on?View.VISIBLE:View.GONE);GradientDrawable d=round(Color.TRANSPARENT,3);int width=Math.max(dp(18),Math.round(Math.max(dp(220),finder.getWidth())*(.07f+.25f*power/100f)));d.setStroke(width,flashColor);border.setBackground(d);WindowManager.LayoutParams lp=getWindow().getAttributes();lp.screenBrightness=on?Math.max(.25f,(float)Math.sqrt(power/100f)):-1f;getWindow().setAttributes(lp);flashBtn.setTextColor(on?flashColor:-1);}
  void chooseSticker(){if(!canChange())return;new AlertDialog.Builder(this).setTitle("Foto sobreposta").setItems(new String[]{"Escolher imagem","Remover imagem"},(d,n)->{if(n==1){sticker=null;stickerView.setImageDrawable(null);stickerView.setVisibility(View.GONE);return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("image/*");i.addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(i,20);}).show();}
  @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req!=20||result!=RESULT_OK||data==null||data.getData()==null)return;try{sticker=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),data.getData()),(d,i,src)->{int w=i.getSize().getWidth(),h=i.getSize().getHeight();float sc=Math.min(1f,1024f/Math.max(w,h));d.setTargetSize(Math.max(1,Math.round(w*sc)),Math.max(1,Math.round(h*sc)));d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});stickerView.setImageBitmap(sticker);stickerView.setVisibility(View.VISIBLE);positionSticker();}catch(Exception e){say("Não foi possível abrir a imagem.");}}
  void positionSticker(){if(sticker==null||finder.getWidth()==0)return;int w=Math.round(finder.getWidth()*.43f),h=Math.min(Math.round(finder.getHeight()*.3f),Math.round(w*(float)sticker.getHeight()/sticker.getWidth()));FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)stickerView.getLayoutParams();p.width=w;p.height=Math.max(1,h);stickerView.setLayoutParams(p);stickerView.setX(sx*finder.getWidth()-w/2f);stickerView.setY(sy*finder.getHeight()-h/2f);}
  void paintSticker(Bitmap dest,Bitmap b,float x,float y){if(b==null)return;float w=dest.getWidth()*.43f,h=w*b.getHeight()/b.getWidth(),max=dest.getHeight()*.3f;if(h>max){w*=max/h;h=max;}float l=Math.max(0,Math.min(dest.getWidth()-w,x*dest.getWidth()-w/2)),t=Math.max(0,Math.min(dest.getHeight()-h,y*dest.getHeight()-h/2));new Canvas(dest).drawBitmap(b,null,new RectF(l,t,l+w,t+h),new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG));}
  int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
  TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextColor(-1);t.setTextSize(size);t.setPadding(0,dp(5),0,dp(5));return t;}
  Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(-1);b.setBackground(round(Color.TRANSPARENT,18));b.setPadding(dp(3),0,dp(3),0);b.setTextSize(12);b.setOnClickListener(v->r.run());return b;}
  void add(LinearLayout l,Button b){l.addView(b,new LinearLayout.LayoutParams(0,dp(40),1));}
  void say(String s){status.setText(s);}
  void updateButtons(){
    if(focusLockBtn!=null){focusLockBtn.setText(focusLocked?"⌖ AF/AE 🔒":"⌖ AF/AE");focusLockBtn.setTextColor(focusLocked?0xffb2f5d9:-1);focusLockBtn.setEnabled(camera!=null&&!busy&&!exporting&&recording==null);}
    audioMeterPanel.setVisibility(mode==2?View.VISIBLE:View.GONE);\n    modePhoto.setTextColor(-1);modePortrait.setTextColor(-1);modeVideo.setTextColor(-1);modePhoto.setBackground(round(mode==0?0xff242424:Color.BLACK,22));modePortrait.setBackground(round(mode==1?0xff242424:Color.BLACK,22));modeVideo.setBackground(round(mode==2?0xff242424:Color.BLACK,22));
    blurBar.setVisibility(View.GONE);blurText.setVisibility(View.GONE);previewToggle.setVisibility(mode==1?View.VISIBLE:View.GONE);previewToggle.setChecked(livePortrait);previewToggle.setEnabled(canChange());portraitTools.setVisibility(mode==1?View.VISIBLE:View.GONE);bokehBtn.setTextColor(circleBokeh?0xffffd36a:-1);fpsBtn.setVisibility(mode==2?View.VISIBLE:View.GONE);fpsBtn.setText(fpsLabel());editTools.setVisibility(mode==2&&(recording!=null||lastVideo!=null)?View.VISIBLE:View.GONE);
    flashBtn.setVisibility(front?View.VISIBLE:View.GONE);torchBtn.setVisibility(front?View.GONE:View.VISIBLE);quality.setVisibility(mode==2?View.VISIBLE:View.GONE);
    pauseBtn.setVisibility(mode==2&&recording!=null?View.VISIBLE:View.GONE);pauseBtn.setText(paused?"▶ Retomar":"Ⅱ Pausar");
    trimBtn.setVisibility(mode==2&&lastVideo!=null&&recording==null?View.VISIBLE:View.GONE);overlayBtn.setEnabled(canChange());flip.setEnabled(canChange());
    shutter.setText(countdown!=null?"×":mode==2&&recording!=null?"■":"");shutter.setTextSize(30);shutter.setTextColor(mode==2?Color.WHITE:Color.BLACK);GradientDrawable inner=round(mode==2?0xffef454b:Color.WHITE,50);GradientDrawable outer=round(Color.BLACK,50);outer.setStroke(dp(2),Color.WHITE);android.graphics.drawable.LayerDrawable d=new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{outer,inner});d.setLayerInset(1,dp(6),dp(6),dp(6),dp(6));shutter.setBackground(d);
    shutter.setContentDescription(mode==2?(recording==null?"Gravar":"Parar"):"Tirar foto");
  }
  Range<Integer> fpsRange(androidx.camera.core.CameraInfo info,int requested){if(info==null)return null;Set<Range<Integer>> ranges=info.getSupportedFrameRateRanges();if(ranges==null||ranges.isEmpty())return null;Range<Integer> best=null;int span=Integer.MAX_VALUE;for(Range<Integer> r:ranges){if(r.getLower()==requested&&r.getUpper()==requested)return r;if(r.getLower()<=requested&&r.getUpper()>=requested){int width=r.getUpper()-r.getLower();if(width<span){span=width;best=r;}}}return best;}
  boolean exactFps(androidx.camera.core.CameraInfo info,int requested){if(info==null)return false;Set<Range<Integer>> ranges=info.getSupportedFrameRateRanges();if(ranges==null)return false;for(Range<Integer> r:ranges)if(r.getLower()==requested&&r.getUpper()==requested)return true;return false;}
  void fpsDialog(){if(!canChange()||mode!=2)return;androidx.camera.core.CameraInfo info=camera!=null?camera.getCameraInfo():null;ArrayList<Integer> values=new ArrayList<>();ArrayList<String> labels=new ArrayList<>();values.add(0);labels.add("Automático");if(exactFps(info,24)){values.add(24);labels.add("24 FPS • cinema");}if(fpsRange(info,30)!=null){values.add(30);labels.add("30 FPS • normal");}boolean has60=!night&&fpsRange(info,60)!=null;if(has60){values.add(60);labels.add("60 FPS • mais fluido");}int selected=values.indexOf(videoFps);if(selected<0)selected=0;String note=has60?"60 FPS é um alvo; a câmera pode variar conforme a resolução e a combinação de recursos.":"60 FPS não foi informado como compatível pela câmera atual.\n\nA tela de 60 Hz não garante gravação a 60 FPS.";if(night)note+="\n\nO modo Noite limita a seleção de FPS alto.";new AlertDialog.Builder(this).setTitle("FPS do vídeo").setMessage(note).setSingleChoiceItems(labels.toArray(new String[0]),selected,(d,n)->{videoFps=values.get(n);if(videoFps==60&&night){night=false;nightBtn.setTextColor(-1);}fpsBtn.setText(fpsLabel());d.dismiss();bind();}).setNegativeButton("Cancelar",null).show();}
  String fpsLabel(){return videoFps==0?"FPS Auto":night&&videoFps==30?"30 FPS max":videoFps+" FPS";}
  void toggleNight(){if(!canChange())return;night=!night;if(night&&videoFps==60)videoFps=30;fpsBtn.setText(fpsLabel());nightBtn.setTextColor(night?0xffffd36a:-1);bind();}
  LinearLayout createAudioMeterPanel(){LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.HORIZONTAL);card.setGravity(Gravity.CENTER_VERTICAL);card.setPadding(dp(12),dp(7),dp(12),dp(7));card.setBackground(round(0xff141a20,15));TextView title=label("♫  ÁUDIO",12);title.setTextColor(0xffb2f5d9);card.addView(title);LinearLayout bars=new LinearLayout(this);bars.setGravity(Gravity.CENTER_VERTICAL);bars.setPadding(dp(12),0,dp(9),0);int[] heights={8,13,19,24,17,27,20,14,22,11,16,8};for(int h:heights){View bar=new View(this);bar.setBackground(round(0xff4a746b,4));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(3),dp(h));lp.setMargins(dp(2),0,dp(2),0);bars.addView(bar,lp);}card.addView(bars,new LinearLayout.LayoutParams(0,-1,1));TextView state=label("MIC\nPRONTO",10);state.setGravity(Gravity.CENTER);state.setTextColor(0xffb2f5d9);card.addView(state);card.setContentDescription("Interface de medidor de áudio. Ainda sem leitura real de amplitude.");return card;}
  void toggleFocusLock(){if(camera==null||recording!=null||busy||exporting)return;focusLocked=!focusLocked;if(!focusLocked){camera.getCameraControl().cancelFocusAndMetering();say("Foco e exposição automáticos");}else{MeteringPoint p=preview.getMeteringPointFactory().createPoint(preview.getWidth()/2f,preview.getHeight()/2f);FocusMeteringAction.Builder b=new FocusMeteringAction.Builder(p).setAutoCancelDuration(5,TimeUnit.MINUTES);b.setFocusMode(FocusMeteringAction.FLAG_AF);b.setExposureMode(FocusMeteringAction.FLAG_AE);camera.getCameraControl().startFocusAndMetering(b.build());say("Foco/exposição travados por até 5 minutos");}updateButtons();}
  void selectMode(int m){if(!canChange()||mode==m)return;mode=m;focusLocked=false;updateButtons();bind();}
  @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);
    if(r==1&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startCamera();
    else if(r==1)say("Permissão da câmera necessária.");
  }
  void startCamera(){var f=ProcessCameraProvider.getInstance(this);f.addListener(()->{try{provider=f.get();bind();}catch(Exception e){say("Câmera indisponível: "+e.getMessage());}},ContextCompat.getMainExecutor(this));}
  void bind(){
    if(provider==null)return;generation++;long token=generation;focusLocked=false;if(focusLockBtn!=null)focusLockBtn.setText("⌖ AF/AE");exposure=0;lastSample=0;lastPortrait=0;lastEV=0;smoothedEV=0;torch=false;torchBtn.setTextColor(-1);hidePortrait();zoomBtn.setText("1× Zoom");
    CameraSelector sel=front?CameraSelector.DEFAULT_FRONT_CAMERA:CameraSelector.DEFAULT_BACK_CAMERA;androidx.camera.core.CameraInfo selectedInfo=null;try{selectedInfo=provider.getCameraInfo(sel);}catch(Exception ignored){}if(mode==2&&night&&videoFps==60){videoFps=30;fpsBtn.setText(fpsLabel());}Range<Integer> requestedFps=mode==2&&videoFps>0?fpsRange(selectedInfo,videoFps):null;if(mode==2&&videoFps>0&&requestedFps==null){videoFps=0;fpsBtn.setText("FPS Auto");}provider.unbindAll(); camera=null;photo=null;video=null;
    Preview p=new Preview.Builder().build(); p.setSurfaceProvider(preview.getSurfaceProvider());
    ImageAnalysis a=new ImageAnalysis.Builder().setTargetResolution(new Size(320,240)).setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
    a.setAnalyzer(analysisWorker,frame->analyze(frame,token));
    try{
      if(mode==2){
        Recorder rec=new Recorder.Builder().setQualitySelector(QualitySelector.from(hd?Quality.FHD:Quality.HD,FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))).build();
        VideoCapture.Builder<Recorder> vb=new VideoCapture.Builder<>(rec);
        if(night&&(videoFps==0||videoFps==30))vb.setTargetFrameRate(new Range<>(15,30));else if(videoFps>0&&requestedFps!=null)vb.setTargetFrameRate(requestedFps);
        try{if(Recorder.getVideoCapabilities(provider.getCameraInfo(sel)).isStabilizationSupported())vb.setVideoStabilizationEnabled(true);}catch(Exception ignored){}
        video=vb.build();
        try{camera=provider.bindToLifecycle(this,sel,p,video,a);say("Vídeo • "+(videoFps==0?"FPS automático":videoFps+" FPS desejados")+" • proteção adaptativa");}
        catch(Exception e){provider.unbindAll();if(videoFps==60){videoFps=0;fpsBtn.setText("FPS Auto");Recorder fallbackRec=new Recorder.Builder().setQualitySelector(QualitySelector.from(hd?Quality.FHD:Quality.HD,FallbackStrategy.lowerQualityOrHigherThan(Quality.HD))).build();VideoCapture.Builder<Recorder> fallbackBuilder=new VideoCapture.Builder<>(fallbackRec);if(night)fallbackBuilder.setTargetFrameRate(new Range<>(15,30));try{if(Recorder.getVideoCapabilities(provider.getCameraInfo(sel)).isStabilizationSupported())fallbackBuilder.setVideoStabilizationEnabled(true);}catch(Exception ignored){}video=fallbackBuilder.build();try{camera=provider.bindToLifecycle(this,sel,p,video,a);say("60 FPS não combinou com esta configuração; usando FPS automático.");}catch(Exception second){provider.unbindAll();camera=provider.bindToLifecycle(this,sel,p,video);say("Vídeo automático • análise de luz indisponível");}}else{provider.unbindAll();camera=provider.bindToLifecycle(this,sel,p,video);say("Vídeo • análise de luz indisponível neste modo");}}
      }else{
        photo=new ImageCapture.Builder().setCaptureMode(night?ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY:ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).setJpegQuality(96).build();
        try{camera=provider.bindToLifecycle(this,sel,p,photo,a);say(mode==1?"Retrato • desfoque aplicado ao salvar":"Foto • proteção adaptativa de luzes");}
        catch(Exception e){provider.unbindAll();camera=provider.bindToLifecycle(this,sel,p,photo);say("Foto • análise de luz indisponível");}
      }
    }catch(Exception e){say("Falha ao abrir a câmera: "+e.getMessage());}
    if(camera!=null){exposure=0;applyEV(manualLight?manualEV:0);}
  }
  void hidePortrait(){if(portraitPreview!=null){portraitPreview.setVisibility(View.GONE);portraitPreview.setImageDrawable(null);}}
  void applyEV(float ev){if(camera==null)return;ExposureState state=camera.getCameraInfo().getExposureState();if(!state.isExposureCompensationSupported())return;double step=state.getExposureCompensationStep().doubleValue();if(step<=0)return;Range<Integer> r=state.getExposureCompensationRange();int index=Math.max(r.getLower(),Math.min(r.getUpper(),(int)Math.round(ev/step)));if(index!=exposure||ev==0){exposure=index;camera.getCameraControl().setExposureCompensationIndex(index);}}
  void analyze(ImageProxy frame,long token){
    try{
      long now=SystemClock.elapsedRealtime();if(token!=generation)return;
      if(protect&&!manualLight&&now-lastSample>=450){lastSample=now;ImageProxy.PlaneProxy y=frame.getPlanes()[0];ByteBuffer b=y.getBuffer();int row=y.getRowStride(),pix=y.getPixelStride();int[] hist=new int[256];int total=0,centerN=0;long center=0;
        for(int j=0;j<frame.getHeight();j+=6)for(int i=0;i<frame.getWidth();i+=6){int off=j*row+i*pix;if(off>=b.limit())continue;int v=b.get(off)&255;hist[v]++;total++;if(i>frame.getWidth()/4&&i<frame.getWidth()*3/4&&j>frame.getHeight()/4&&j<frame.getHeight()*3/4){center+=v;centerN++;}}
        if(total>0&&centerN>0){float target=TBXLight.target(hist,total,(float)center/centerN);runOnUiThread(()->{if(token!=generation||camera==null||!protect||manualLight)return;smoothedEV=smoothedEV*.68f+target*.32f;applyEV(smoothedEV);});}
      }
      if(mode==1&&livePortrait&&!busy&&blurStrength>0&&now-lastPortrait>=450&&previewWorking.compareAndSet(false,true)){
        lastPortrait=now;try{Bitmap raw=frame.toBitmap();Matrix m=new Matrix();m.postRotate(frame.getImageInfo().getRotationDegrees());if(front)m.postScale(-1,1);Bitmap rotated=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),m,true);if(raw!=rotated)raw.recycle();
          final Bitmap image=rotated;final int strength=blurStrength;
          previewSegmenter.process(InputImage.fromBitmap(image,0)).addOnSuccessListener(analysisWorker,mask->{try{Bitmap result=compose(image,mask,strength,false);runOnUiThread(()->{if(token==generation&&mode==1&&livePortrait&&blurStrength>0&&!busy){portraitPreview.setImageBitmap(result);portraitPreview.setVisibility(View.VISIBLE);}else result.recycle();});}catch(Exception e){runOnUiThread(()->{if(token==generation)hidePortrait();});}finally{image.recycle();previewWorking.set(false);}}).addOnFailureListener(analysisWorker,e->{image.recycle();previewWorking.set(false);runOnUiThread(()->{if(token==generation)hidePortrait();});});
        }catch(Exception e){previewWorking.set(false);}
      }
    }catch(Exception ignored){}finally{frame.close();}
  }
  ContentValues media(String extension,String mime,String folder){
    ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,"TBX_"+System.currentTimeMillis()+extension);
    v.put(MediaStore.MediaColumns.MIME_TYPE,mime);v.put(MediaStore.MediaColumns.RELATIVE_PATH,folder+"/TBX Camera");return v;
  }
  void capture(){
    if(photo==null||busy)return;busy=true;shutter.setEnabled(false);hidePortrait();tone(ToneGenerator.TONE_PROP_BEEP);say("Capturando…");
    int strength=mode==1?blur:0;captureLift=shadowLift;
    if(strength==0&&sticker==null&&captureLift==0){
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
  void finishPhoto(String s){busy=false;shutter.setEnabled(true);updateButtons();refreshThumbnail();say(s);}
  void processPortrait(File file,int strength){
    Bitmap source=null;
    try{
      BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getPath(),opts);
      opts.inSampleSize=1;int limit=strength>0?2600:6000;while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>limit)opts.inSampleSize*=2;opts.inMutable=true;
      opts.inJustDecodeBounds=false;source=BitmapFactory.decodeFile(file.getPath(),opts);
      if(source==null)throw new IOException("Imagem inválida");
      ExifInterface exif=new ExifInterface(file);int rotation=exif.getRotationDegrees();Matrix m=new Matrix();
      if(exif.isFlipped())m.postScale(-1,1);m.postRotate(rotation);
      if(!m.isIdentity()){Bitmap corrected=Bitmap.createBitmap(source,0,0,source.getWidth(),source.getHeight(),m,true);if(corrected!=source)source.recycle();source=corrected;}
      final Bitmap original=source;
      float scale=Math.min(1f,384f/Math.max(original.getWidth(),original.getHeight()));
      Bitmap small=Bitmap.createScaledBitmap(original,Math.max(1,Math.round(original.getWidth()*scale)),Math.max(1,Math.round(original.getHeight()*scale)),true);
      if(strength==0){Bitmap out=original.isMutable()?original:original.copy(Bitmap.Config.ARGB_8888,true);applyShadows(out,captureLift);paintSticker(out,sticker,sx,sy);lastMedia=saveBitmap(out);if(out!=original)out.recycle();if(small!=original)small.recycle();original.recycle();file.delete();runOnUiThread(()->finishPhoto("Foto salva."));return;}
      segmenter.process(InputImage.fromBitmap(small,0))
        .addOnSuccessListener(worker,mask->{
          Bitmap result=null;
          try{result=compose(original,mask,strength,true);if(circleBokeh||studioLight||cinema!=0)TBXPortrait.apply(original,result,mask,strength,circleBokeh,studioLight,cinema);applyShadows(result,captureLift);paintSticker(result,sticker,sx,sy);lastMedia=saveBitmap(result);runOnUiThread(()->finishPhoto("Retrato salvo na galeria."));}
          catch(Exception e){fallback(file,"Falha no efeito; foto original salva.");}
          finally{if(result!=null)result.recycle();if(small!=original)small.recycle();original.recycle();file.delete();}
        }).addOnFailureListener(worker,e->{fallback(file,"Segmentação indisponível; foto original salva.");if(small!=original)small.recycle();original.recycle();file.delete();});
    }catch(Exception e){if(source!=null)source.recycle();fallback(file,"Falha no efeito; foto original salva.");file.delete();}
  }
  Bitmap compose(Bitmap original,SegmentationMask mask,int strength,boolean finishingPhoto){
    int w=original.getWidth(),h=original.getHeight(),mw=mask.getWidth(),mh=mask.getHeight();
    FloatBuffer confidence=mask.getBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer();confidence.rewind();
    float[] matte=new float[mw*mh];confidence.get(matte);float max=0;int foreground=0;for(float v:matte){max=Math.max(max,v);if(v>.55f)foreground++;}
    if(max<.48f||foreground<matte.length*.008f)throw new IllegalStateException("Pessoa não encontrada");
    float factor=3f+strength*.10f;int bw=Math.max(12,Math.round(w/factor)),bh=Math.max(12,Math.round(h/factor));Bitmap low=Bitmap.createScaledBitmap(original,bw,bh,true);int[] px=new int[bw*bh],tmp=new int[px.length];low.getPixels(px,0,bw,0,0,bw,bh);low.recycle();
    int rad=Math.max(1,Math.round(strength*.055f));for(int pass=0;pass<3;pass++){boxPass(px,tmp,bw,bh,rad,true);boxPass(tmp,px,bw,bh,rad,false);}
    Bitmap smooth=Bitmap.createBitmap(px,bw,bh,Bitmap.Config.ARGB_8888),background=Bitmap.createScaledBitmap(smooth,w,h,true);if(background!=smooth)smooth.recycle();
    Bitmap output=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);int[] fg=new int[w],bg=new int[w],out=new int[w];int style=finishingPhoto?portraitStyle:0;
    for(int y=0;y<h;y++){original.getPixels(fg,0,w,0,y,w,1);background.getPixels(bg,0,w,0,y,w,1);float my=Math.max(0,Math.min(mh-1,(y+.5f)*mh/h-.5f));int y0=(int)my,y1=Math.min(mh-1,y0+1);float fy=my-y0;
      for(int x=0;x<w;x++){float mx=Math.max(0,Math.min(mw-1,(x+.5f)*mw/w-.5f));int x0=(int)mx,x1=Math.min(mw-1,x0+1);float fx=mx-x0;
        float a=(matte[y0*mw+x0]*(1-fx)+matte[y0*mw+x1]*fx)*(1-fy)+(matte[y1*mw+x0]*(1-fx)+matte[y1*mw+x1]*fx)*fy;
        a=Math.max(0,Math.min(1,(a-.25f)/.58f));a=a*a*(3-2*a);int f=fg[x],b=bg[x];int rr=Math.round(((f>>16)&255)*a+((b>>16)&255)*(1-a)),gg=Math.round(((f>>8)&255)*a+((b>>8)&255)*(1-a)),bb=Math.round((f&255)*a+(b&255)*(1-a));
        out[x]=0xff000000|(TBXLight.tone(rr,style)<<16)|(TBXLight.tone(gg,style)<<8)|TBXLight.tone(bb,style);}
      output.setPixels(out,0,w,0,y,w,1);}
    background.recycle();return output;
  }
  void applyShadows(Bitmap image,int strength){if(strength<=0)return;int w=image.getWidth(),h=image.getHeight();int[] row=new int[w];int[] lut=TBXShadow.lut(strength);
    for(int y=0;y<h;y++){image.getPixels(row,0,w,0,y,w,1);for(int x=0;x<w;x++)row[x]=TBXShadow.apply(row[x],lut);image.setPixels(row,0,w,0,y,w,1);}}
  void boxPass(int[] src,int[] dst,int w,int h,int radius,boolean horiz){
    int lines=horiz?h:w,len=horiz?w:h,div=radius*2+1;for(int line=0;line<lines;line++){int rr=0,gg=0,bb=0;
      for(int k=-radius;k<=radius;k++){int t=Math.max(0,Math.min(len-1,k)),c=src[horiz?line*w+t:t*w+line];rr+=(c>>16)&255;gg+=(c>>8)&255;bb+=c&255;}
      for(int x=0;x<len;x++){dst[horiz?line*w+x:x*w+line]=0xff000000|((rr/div)<<16)|((gg/div)<<8)|(bb/div);int a=Math.max(0,Math.min(len-1,x-radius)),b=Math.max(0,Math.min(len-1,x+radius+1)),ca=src[horiz?line*w+a:a*w+line],cb=src[horiz?line*w+b:b*w+line];rr+=((cb>>16)&255)-((ca>>16)&255);gg+=((cb>>8)&255)-((ca>>8)&255);bb+=(cb&255)-(ca&255);}
    }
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
  void pauseVideo(){if(recording==null||finishing)return;tone(ToneGenerator.TONE_PROP_BEEP);if(paused){recording.resume();pausedTotal+=SystemClock.elapsedRealtime()-pauseTime;clock.setBase(started+pausedTotal);clock.start();paused=false;say("Gravando…");}else{recording.pause();pauseTime=SystemClock.elapsedRealtime();clock.stop();paused=true;say("Gravação pausada");}updateButtons();}
  void toggleVideo(){
    if(exporting)return;if(recording!=null){if(finishing)return;finishing=true;recording.stop();clock.stop();shutter.setEnabled(false);say("Finalizando…");return;}if(video==null)return;
    final Bitmap b=sticker;final float x=sx,y=sy;final int lift=shadowLift;
    MediaStoreOutputOptions options=new MediaStoreOutputOptions.Builder(getContentResolver(),MediaStore.Video.Media.EXTERNAL_CONTENT_URI).setContentValues(media(".mp4","video/mp4",Environment.DIRECTORY_MOVIES)).build();
    try{PendingRecording pending=video.getOutput().prepareRecording(this,options);boolean audio=checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED;if(audio)pending=pending.withAudioEnabled();
      paused=false;finishing=false;started=SystemClock.elapsedRealtime();pausedTotal=0;
      recording=pending.start(ContextCompat.getMainExecutor(this),event->{
        if(event instanceof VideoRecordEvent.Start){tone(ToneGenerator.TONE_PROP_ACK);clock.setBase(started);clock.setVisibility(View.VISIBLE);clock.start();say(audio?"Gravando…":"Gravando sem áudio…");}
        if(event instanceof VideoRecordEvent.Finalize){tone(ToneGenerator.TONE_PROP_BEEP2);VideoRecordEvent.Finalize f=(VideoRecordEvent.Finalize)event;recording=null;paused=false;finishing=false;clock.stop();clock.setVisibility(View.GONE);shutter.setEnabled(true);
          if(!f.hasError()){lastVideo=f.getOutputResults().getOutputUri();lastMedia=lastVideo;refreshThumbnail();say("Vídeo salvo.");if(b!=null||lift>0)exportVideo(lastVideo,0,-1,b,x,y,lift);}else say("Erro: "+f.getError());updateButtons();}
      });updateButtons();
    }catch(Exception e){say("Não foi possível gravar: "+e.getMessage());}
  }
  long duration(Uri u){try(MediaMetadataRetriever m=new MediaMetadataRetriever()){m.setDataSource(this,u);return Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));}catch(Exception e){return 0;}}
  void trimDialog(){if(!canChange()||lastVideo==null)return;long d=duration(lastVideo);if(d<500){say("Vídeo muito curto.");return;}
    LinearLayout p=new LinearLayout(this);p.setOrientation(1);p.setPadding(dp(16),dp(10),dp(16),dp(10));TextView t=label("Início: 0,0 s",14),u=label("Fim: "+d/1000f+" s",14);SeekBar a=newSlider(),b=newSlider();int max=(int)Math.min(Integer.MAX_VALUE,d);a.setMax(max);b.setMax(max);b.setProgress(max);p.addView(t);p.addView(a);p.addView(u);p.addView(b);
    SeekBar.OnSeekBarChangeListener l=new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){}public void onProgressChanged(SeekBar s,int v,boolean user){t.setText(String.format(java.util.Locale.US,"Início: %.1f s",a.getProgress()/1000f));u.setText(String.format(java.util.Locale.US,"Fim: %.1f s",b.getProgress()/1000f));}};a.setOnSeekBarChangeListener(l);b.setOnSeekBarChangeListener(l);
    showPanel("Cortar último vídeo",p,"Salvar corte",()->{if(b.getProgress()-a.getProgress()<300){say("Selecione ao menos 0,3 s.");return;}exportVideo(lastVideo,a.getProgress(),b.getProgress(),null,0,0,0);});}
  void exportVideo(Uri input,long start,long end,Bitmap b,float x,float y,int lift){
    if(exporting)return;exporting=true;shutter.setEnabled(false);updateButtons();say(lift>0?"Recuperando claridade do vídeo…":b==null?"Exportando corte…":"Aplicando foto ao vídeo…");File out=new File(getCacheDir(),"edit_"+System.nanoTime()+".mp4");
    try{MediaItem.Builder mb=new MediaItem.Builder().setUri(input);if(start>0||end>=0){MediaItem.ClippingConfiguration.Builder cb=new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start);if(end>=0)cb.setEndPositionMs(end);mb.setClippingConfiguration(cb.build());}
      EditedMediaItem.Builder ed=new EditedMediaItem.Builder(mb.build());ArrayList<Effect> effects=new ArrayList<>();if(lift>0)effects.add(SingleColorLut.createFromCube(TBXShadow.cube(lift)));
      if(b!=null){int w,h,rot;try(MediaMetadataRetriever m=new MediaMetadataRetriever()){m.setDataSource(this,input);w=Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));h=Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));rot=Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));}if(rot==90||rot==270){int z=w;w=h;h=z;}Bitmap layer=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);paintSticker(layer,b,x,y);effects.add(new OverlayEffect(ImmutableList.of(BitmapOverlay.createStaticBitmapOverlay(layer))));}
      if(!effects.isEmpty())ed.setEffects(new Effects(Collections.emptyList(),effects));
      transformer=new Transformer.Builder(this).addListener(new Transformer.Listener(){public void onCompleted(Composition c,ExportResult r){worker.execute(()->{try{Uri saved=copyVideo(out);runOnUiThread(()->{lastVideo=saved;lastMedia=saved;finishExport("Vídeo editado salvo. Original preservado.");});}catch(Exception e){runOnUiThread(()->finishExport("Falha ao salvar; original preservado."));}finally{out.delete();}});}public void onError(Composition c,ExportResult r,ExportException e){out.delete();finishExport("Edição falhou; original preservado.");}}).build();transformer.start(ed.build(),out.getAbsolutePath());
    }catch(Exception e){out.delete();finishExport("Edição indisponível; original preservado.");}
  }
  Uri copyVideo(File f)throws IOException{ContentValues v=media(".mp4","video/mp4",Environment.DIRECTORY_MOVIES);v.put(MediaStore.MediaColumns.IS_PENDING,1);Uri u=getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,v);if(u==null)throw new IOException();try(InputStream in=new FileInputStream(f);OutputStream out=getContentResolver().openOutputStream(u)){if(out==null)throw new IOException();byte[] data=new byte[65536];int n;while((n=in.read(data))!=-1)out.write(data,0,n);}catch(Exception e){getContentResolver().delete(u,null,null);throw new IOException(e);}v.clear();v.put(MediaStore.MediaColumns.IS_PENDING,0);getContentResolver().update(u,v,null,null);return u;}
  void finishExport(String m){exporting=false;transformer=null;shutter.setEnabled(true);updateButtons();refreshThumbnail();say(m);}
  @Override protected void onStop(){if(countdown!=null)cancelCountdown();if(recording!=null&&!finishing){finishing=true;recording.stop();}super.onStop();}
  @Override protected void onDestroy(){if(provider!=null)provider.unbindAll();if(transformer!=null)transformer.cancel();if(segmenter!=null)segmenter.close();if(previewSegmenter!=null)previewSegmenter.close();if(tones!=null)tones.release();galleryWorker.shutdown();analysisWorker.shutdown();worker.shutdown();super.onDestroy();}
}
