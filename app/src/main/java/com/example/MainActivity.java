package com.example;

import android.app.AlertDialog;
 import android.content.Intent;
 import android.media.AudioAttributes;
 import android.media.AudioManager;
 import android.media.SoundPool;
 import android.os.Bundle;
 import android.os.Handler;
 import android.os.Looper;
 import android.provider.Settings;
 import android.speech.tts.TextToSpeech;
 import android.view.GestureDetector;
 import android.view.MotionEvent;
 import android.view.View;
 import android.view.WindowManager;
 import android.view.Gravity;
 import android.widget.FrameLayout;
 import android.widget.LinearLayout;
 import android.widget.Button;
 import android.widget.TextView;
 
 import androidx.appcompat.app.AppCompatActivity;
 
 import java.util.ArrayList;
 import java.util.List;
 import java.util.Locale;
 import java.util.Random;
 
 public class MainActivity extends AppCompatActivity {
 
     private static final int TOTAL_ROUNDS = 5;
     private static final long REACTION_WINDOW_MS = 3000L;
     private static final long NEXT_ROUND_DELAY_MS = 2500L;
 
     private TextToSpeech tts;
     private boolean isTtsReady = false;
     private String pendingSpeech = null;
 
     private final List<TextToSpeech.EngineInfo> availableEngines = new ArrayList<>();
     private int menuEngineIndex = 0;
     private int activeEngineIndex = -1;
     private String activeEnginePackage = null;
     private boolean isInTtsMenu = false;
 
     private TextView statusText;
     private GestureDetector gestureDetector;
 
     private final Handler handler = new Handler(Looper.getMainLooper());
     private final Random random = new Random();
 
     private SoundPool soundPool;
     private int whistleSound, stepSound, kickSound, saveSound, goalSound, errorSound;
     private boolean whistleLoaded, stepLoaded, kickLoaded, saveLoaded, goalLoaded, errorLoaded;
     private boolean pendingWhistle;
 
     private final String[] directions = {"kiri", "tengah", "kanan"};
 
     private int currentRound = 0;
     private int savesCount = 0;
     private int goalsConceded = 0;
 
     private boolean isGameActive = false;
     private boolean isWaitingForSave = false;
     private boolean hasRespondedThisRound = false;
     private String targetDirection = "tengah";
 
     private final Runnable reactionTimeoutRunnable = new Runnable() {
         @Override
         public void run() {
             if (!isGameActive || isInTtsMenu || !isWaitingForSave || hasRespondedThisRound) return;
 
             isWaitingForSave = false;
             goalsConceded++;
             playGoal();
             speak("Terlambat! Gol! Bola ke arah " + targetDirection + ". " + formatScore());
             scheduleNextRound();
         }
     };
 
     private final Runnable startShotRunnable = new Runnable() {
         @Override
         public void run() {
             if (!isGameActive || isInTtsMenu) return;
             triggerShot();
         }
     };
 
     private final Runnable nextRoundRunnable = new Runnable() {
         @Override
         public void run() {
             if (!isInTtsMenu) {
                 nextRound();
             }
         }
     };
 
     @Override
     protected void onCreate(Bundle savedInstanceState) {
         super.onCreate(savedInstanceState);
 
         setVolumeControlStream(AudioManager.STREAM_MUSIC);
         getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
 
         FrameLayout rootLayout = new FrameLayout(this);
         rootLayout.setLayoutParams(new FrameLayout.LayoutParams(
                 FrameLayout.LayoutParams.MATCH_PARENT,
                 FrameLayout.LayoutParams.MATCH_PARENT
         ));
         rootLayout.setBackgroundColor(0xFF0A2E1A);
 
         LinearLayout menuLayout = new LinearLayout(this);
         menuLayout.setOrientation(LinearLayout.VERTICAL);
         menuLayout.setGravity(Gravity.CENTER_HORIZONTAL);
         menuLayout.setPadding(32, 32, 32, 32);
 
         TextView headerText = new TextView(this);
         headerText.setText("Lucky Developer");
         headerText.setTextSize(24);
         headerText.setTextColor(0xFFFFFFFF);
         headerText.setGravity(Gravity.CENTER);
         headerText.setPadding(0, 24, 0, 32);
 
         menuLayout.addView(headerText, new LinearLayout.LayoutParams(
                 LinearLayout.LayoutParams.MATCH_PARENT,
                 LinearLayout.LayoutParams.WRAP_CONTENT
         ));
 
         Button startButton = new Button(this);
         startButton.setText("Mulai Game");
         startButton.setContentDescription("Mulai Game. Tekan untuk memulai permainan penalti.");
 
         menuLayout.addView(startButton, createButtonParams());
 
         startButton.setOnClickListener(new View.OnClickListener() {
             @Override
             public void onClick(View v) {
                 if (!isGameActive) {
                     startNewGame();
                 } else {
                     speak("Permainan sedang berlangsung. Ronde " + currentRound + ".");
                 }
             }
         });
 
         Button ttsButton = new Button(this);
         ttsButton.setText("Pilih Mesin TTS");
         ttsButton.setContentDescription(
                 "Pilih Mesin TTS, termasuk mesin TTS pihak ketiga yang terpasang."
         );
 
         menuLayout.addView(ttsButton, createButtonParams());
 
         ttsButton.setOnClickListener(new View.OnClickListener() {
             @Override
             public void onClick(View v) {
                 showTtsEngineMenu();
             }
         });
 
         Button settingsButton = new Button(this);
         settingsButton.setText("Pengaturan TTS Android");
 
         menuLayout.addView(settingsButton, createButtonParams());
 
         settingsButton.setOnClickListener(new View.OnClickListener() {
             @Override
             public void onClick(View v) {
                 openSystemTtsSettings();
             }
         });
 
         statusText = new TextView(this);
         statusText.setText("Siap bermain. Tekan tombol Mulai Game.");
         statusText.setTextSize(16);
         statusText.setTextColor(0xFFFFFFFF);
         statusText.setGravity(Gravity.CENTER);
         statusText.setPadding(0, 28, 0, 16);
 
         menuLayout.addView(statusText, new LinearLayout.LayoutParams(
                 LinearLayout.LayoutParams.MATCH_PARENT,
                 LinearLayout.LayoutParams.WRAP_CONTENT
         ));
 
         FrameLayout.LayoutParams menuParams = new FrameLayout.LayoutParams(
                 FrameLayout.LayoutParams.MATCH_PARENT,
                 FrameLayout.LayoutParams.WRAP_CONTENT,
                 Gravity.CENTER
         );
 
         rootLayout.addView(menuLayout, menuParams);
 
         setupGestureDetector();
 
         rootLayout.setOnTouchListener(new View.OnTouchListener() {
             @Override
             public boolean onTouch(View v, MotionEvent event) {
                 if (gestureDetector.onTouchEvent(event)) {
                     return true;
                 }
 
                 if (event.getAction() == MotionEvent.ACTION_UP) {
                     v.performClick();
                 }
 
                 return true;
             }
         });
 
         setContentView(rootLayout);
 
         initializeSoundPool();
 
         // TTS hanya disiapkan. Game tidak dimulai otomatis.
         initTextToSpeech(null, false, false);
     }
 
     private LinearLayout.LayoutParams createButtonParams() {
         LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                 LinearLayout.LayoutParams.MATCH_PARENT,
                 LinearLayout.LayoutParams.WRAP_CONTENT
         );
 
         params.setMargins(0, 10, 0, 10);
         return params;
     }
 
     private void showTtsEngineMenu() {
         if (isGameActive) {
             speak("Selesaikan atau reset permainan sebelum mengganti mesin TTS.");
             return;
         }
 
         if (tts == null || !isTtsReady) {
             speak("Mesin TTS masih disiapkan. Silakan coba beberapa saat lagi.");
             return;
         }
 
         loadEnginesList();
 
         if (availableEngines.isEmpty()) {
             speak("Tidak ada mesin TTS yang terdeteksi. Silakan periksa pengaturan TTS Android.");
             openSystemTtsSettings();
             return;
         }
 
         final String[] labels = new String[availableEngines.size()];
         int checkedIndex = 0;
 
         for (int i = 0; i < availableEngines.size(); i++) {
             labels[i] = getEngineLabelAt(i);
 
             String selectedPackage = activeEnginePackage != null
                     ? activeEnginePackage : tts.getDefaultEngine();
 
             if (availableEngines.get(i).name.equals(selectedPackage)) {
                 checkedIndex = i;
             }
         }
 
         menuEngineIndex = checkedIndex;
 
         new AlertDialog.Builder(this)
                 .setTitle("Pilih Mesin TTS")
                 .setSingleChoiceItems(
                         labels,
                         checkedIndex,
                         new android.content.DialogInterface.OnClickListener() {
                             @Override
                             public void onClick(
                                     android.content.DialogInterface dialog,
                                     int which
                             ) {
                                 menuEngineIndex = which;
 
                                 TextToSpeech.EngineInfo selected =
                                         availableEngines.get(which);
 
                                 dialog.dismiss();
                                 applySelectedTtsEngine(selected.name);
                             }
                         }
                 )
                 .setNegativeButton("Batal", null)
                 .show();
     }
 
     private void initTextToSpeech(
             final String preferredEnginePackage,
             final boolean autoStartGame,
             final boolean announceSelection
     ) {
         isTtsReady = false;
 
         if (tts != null) {
             try {
                 tts.stop();
                 tts.shutdown();
             } catch (Exception ignored) {
             }
 
             tts = null;
         }
 
         TextToSpeech.OnInitListener initListener =
                 new TextToSpeech.OnInitListener() {
                     @Override
                     public void onInit(int status) {
                         if (status != TextToSpeech.SUCCESS || tts == null) {
                             isTtsReady = false;
                             playError();
                             return;
                         }
 
                         loadEnginesList();
 
                         if (preferredEnginePackage != null
                                 && !preferredEnginePackage.isEmpty()) {
 
                             activeEnginePackage = preferredEnginePackage;
 
                             for (int i = 0; i < availableEngines.size(); i++) {
                                 if (availableEngines.get(i).name.equals(preferredEnginePackage)) {
                                     activeEngineIndex = i;
                                     menuEngineIndex = i;
                                     break;
                                 }
                             }
                         }
 
                         configureTtsLanguage();
                         isTtsReady = true;
 
                         if (pendingSpeech != null) {
                             String toSay = pendingSpeech;
                             pendingSpeech = null;
                             speak(toSay);
                         } else if (announceSelection) {
                             String label = getEngineLabelAt(menuEngineIndex);
                             speak("Mesin TTS aktif: " + label + ". Tes suara satu dua tiga.");
                         } else {
                             speak(
                                     "Game Penalti Audio siap. Tekan tombol Mulai Game untuk bermain, " +
                                     "atau Pilih Mesin TTS untuk mengganti suara."
                             );
                         }
                     }
                 };
 
         if (preferredEnginePackage != null && !preferredEnginePackage.isEmpty()) {
             tts = new TextToSpeech(this, initListener, preferredEnginePackage);
         } else {
             tts = new TextToSpeech(this, initListener);
         }
     }
 
     private void loadEnginesList() {
         availableEngines.clear();
 
         if (tts != null) {
             List<TextToSpeech.EngineInfo> engines = tts.getEngines();
 
             if (engines != null) {
                 availableEngines.addAll(engines);
             }
 
             String enginePackage = activeEnginePackage;
 
             if (enginePackage == null || enginePackage.isEmpty()) {
                 enginePackage = tts.getDefaultEngine();
             }
 
             for (int i = 0; i < availableEngines.size(); i++) {
                 if (availableEngines.get(i).name.equals(enginePackage)) {
                     activeEngineIndex = i;
                     menuEngineIndex = i;
                     break;
                 }
             }
         }
     }
 
     private void configureTtsLanguage() {
         if (tts == null) return;
 
         Locale indoId = new Locale("id", "ID");
 
         int res = tts.setLanguage(indoId);
 
         if (res == TextToSpeech.LANG_MISSING_DATA
                 || res == TextToSpeech.LANG_NOT_SUPPORTED) {
 
             res = tts.setLanguage(new Locale("id"));
         }
 
         if (res == TextToSpeech.LANG_MISSING_DATA
                 || res == TextToSpeech.LANG_NOT_SUPPORTED) {
 
             tts.setLanguage(Locale.getDefault());
         }
 
         tts.setSpeechRate(1.05f);
         tts.setPitch(1.0f);
     }
 
     private String getEngineLabelAt(int index) {
         if (availableEngines.isEmpty()
                 || index < 0
                 || index >= availableEngines.size()) {
 
             return "mesin bawaan";
         }
 
         TextToSpeech.EngineInfo info = availableEngines.get(index);
 
         if (info.label != null && !info.label.trim().isEmpty()) {
             return info.label.trim();
         }
 
         return info.name;
     }
 
     private void applySelectedTtsEngine(String enginePackage) {
         if (enginePackage == null || enginePackage.isEmpty()) return;
 
         playSave();
 
         activeEnginePackage = enginePackage;
 
         String selectedLabel = enginePackage;
 
         for (TextToSpeech.EngineInfo info : availableEngines) {
             if (info.name.equals(enginePackage)) {
                 selectedLabel = (info.label != null && !info.label.trim().isEmpty())
                         ? info.label.trim() : info.name;
                 break;
             }
         }
 
         pendingSpeech = "Mesin TTS dipilih: " + selectedLabel
                 + ". Tes suara satu dua tiga.";
 
         initTextToSpeech(enginePackage, false, true);
     }
 
     private void openSystemTtsSettings() {
         if (isGameActive) {
             speak("Selesaikan atau reset permainan sebelum membuka pengaturan TTS.");
             return;
         }
 
         speak("Membuka pengaturan teks ke ucapan sistem.");
 
         handler.postDelayed(new Runnable() {
             @Override
             public void run() {
                 try {
                     Intent intent = new Intent("com.android.settings.TTS_SETTINGS");
                     intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                     startActivity(intent);
 
                 } catch (Exception e) {
                     try {
                         Intent fallback = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                         fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                         startActivity(fallback);
 
                     } catch (Exception ignored) {
                         speak("Tidak dapat membuka pengaturan secara otomatis.");
                     }
                 }
             }
         }, 700L);
     }
 
     private void setupGestureDetector() {
         gestureDetector = new GestureDetector(
                 this,
                 new GestureDetector.SimpleOnGestureListener() {
 
                     private static final int SWIPE_THRESHOLD = 80;
                     private static final int SWIPE_VELOCITY_THRESHOLD = 80;
 
                     @Override
                     public boolean onDown(MotionEvent e) {
                         return true;
                     }
 
                     @Override
                     public boolean onSingleTapConfirmed(MotionEvent e) {
                         if (isGameActive) {
                             handlePlayerMove("tengah");
                         }
 
                         return true;
                     }
 
                     @Override
                     public boolean onDoubleTap(MotionEvent e) {
                         if (isGameActive) {
                             String statusInfo =
                                     "Ronde " + currentRound + " dari " + TOTAL_ROUNDS + ". " +
                                     formatScore() + ". Suara aktif: " +
                                     getEngineLabelAt(activeEngineIndex) + ". " +
                                     "Geser kiri atau kanan untuk menepis, ketuk sekali untuk tengah.";
 
                             speak(statusInfo);
                         } else {
                             speak("Game belum dimulai. Tekan tombol Mulai Game.");
                         }
 
                         return true;
                     }
 
                     @Override
                     public void onLongPress(MotionEvent e) {
                         if (!isGameActive) return;
 
                         handler.removeCallbacksAndMessages(null);
 
                         isGameActive = false;
                         isWaitingForSave = false;
 
                         playError();
 
                         if (statusText != null) {
                             statusText.setText(
                                     "Permainan direset. Tekan Mulai Game untuk bermain lagi."
                             );
                         }
 
                         speak("Permainan direset. Tekan tombol Mulai Game untuk memulai lagi.");
                     }
 
                     @Override
                     public boolean onFling(
                             MotionEvent e1,
                             MotionEvent e2,
                             float velocityX,
                             float velocityY
                     ) {
                         if (e1 == null || e2 == null || !isGameActive) {
                             return false;
                         }
 
                         float diffX = e2.getX() - e1.getX();
                         float diffY = e2.getY() - e1.getY();
 
                         if (Math.abs(diffX) > Math.abs(diffY)
                                 && Math.abs(diffX) > SWIPE_THRESHOLD
                                 && Math.abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
 
                             if (diffX < 0) {
                                 handlePlayerMove("kiri");
                             } else {
                                 handlePlayerMove("kanan");
                             }
 
                             return true;
                         }
 
                         return false;
                     }
                 }
         );
     }
 
     private void startNewGame() {
         isInTtsMenu = false;
 
         handler.removeCallbacksAndMessages(null);
 
         currentRound = 0;
         savesCount = 0;
         goalsConceded = 0;
 
         isGameActive = true;
         isWaitingForSave = false;
         hasRespondedThisRound = false;
 
         playWhistle();
 
         if (statusText != null) {
             statusText.setText(
                     "Permainan berlangsung. Ronde " + TOTAL_ROUNDS +
                     ". Geser kiri/kanan atau ketuk tengah."
             );
         }
 
         speak(
                 "Mulai Penalti Audio! " + TOTAL_ROUNDS + " ronde. " +
                 "Geser kiri atau kanan, ketuk sekali tengah. Bersiap!"
         );
 
         handler.postDelayed(new Runnable() {
             @Override
             public void run() {
                 if (isGameActive && !isInTtsMenu) {
                     nextRound();
                 }
             }
         }, 4200L);
     }
 
     private void nextRound() {
         if (!isGameActive || isInTtsMenu) return;
 
         currentRound++;
 
         if (currentRound > TOTAL_ROUNDS) {
             finishGame();
             return;
         }
 
         isWaitingForSave = false;
         hasRespondedThisRound = false;
 
         targetDirection = directions[random.nextInt(directions.length)];
 
         playStep();
         speak("Ronde " + currentRound + ". Ancang-ancang3 Titik﻿");
 
         handler.postDelayed(startShotRunnable, 1400L);
     }
 
     private void triggerShot() {
         if (!isGameActive || isInTtsMenu) return;
 
         isWaitingForSave = true;
         hasRespondedThisRound = false;
 
         playKick();
         speak("Tendang!");
 
         handler.removeCallbacks(reactionTimeoutRunnable);
         handler.postDelayed(reactionTimeoutRunnable, REACTION_WINDOW_MS);
     }
 
     private void handlePlayerMove(String playerDirection) {
         if (!isGameActive || isInTtsMenu) return;
 
         if (!isWaitingForSave) {
             playError();
             speak("Terlalu cepat! Tunggu aba-aba tendang.");
             return;
         }
 
         if (hasRespondedThisRound) {
             return;
         }
 
         hasRespondedThisRound = true;
         isWaitingForSave = false;
 
         handler.removeCallbacks(reactionTimeoutRunnable);
 
         if (playerDirection.equals(targetDirection)) {
             savesCount++;
             playSave();
 
             speak(
                     "Tepis! Berhasil ke " + playerDirection + "! " +
                     formatScore()
             );
 
         } else {
             goalsConceded++;
             playGoal();
 
             speak(
                     "Gol! Ke " + playerDirection +
                     ", bola ke " + targetDirection + ". " +
                     formatScore()
             );
         }
 
         scheduleNextRound();
     }
 
     private void scheduleNextRound() {
         handler.removeCallbacks(nextRoundRunnable);
         handler.postDelayed(nextRoundRunnable, NEXT_ROUND_DELAY_MS);
     }
 
     private void finishGame() {
         isGameActive = false;
         isWaitingForSave = false;
 
         handler.removeCallbacksAndMessages(null);
 
         playWhistle();
 
         String verdict;
 
         if (savesCount >= 4) {
             verdict = "Luar biasa! Penjaga gawang tangguh!";
 
         } else if (savesCount >= 2) {
             verdict = "Cukup bagus!";
 
         } else {
             verdict = "Ayo coba lagi!";
         }
 
         if (statusText != null) {
             statusText.setText(
                     "Selesai. " + formatScore() +
                     ". Tekan Mulai Game untuk bermain lagi."
             );
         }
 
         speak(
                 "Selesai! " + formatScore() + ". " +
                 verdict + " Tekan tombol Mulai Game untuk main lagi."
         );
     }
 
     private String formatScore() {
         return "Tepis " + savesCount + ", kebobolan " + goalsConceded;
     }
 
     private void speak(String text) {
         if (text == null || text.isEmpty()) return;
 
         if (!isTtsReady || tts == null) {
             pendingSpeech = text;
             return;
         }
 
         Bundle params = new Bundle();
         params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f);
 
         tts.speak(
                 text,
                 TextToSpeech.QUEUE_FLUSH,
                 params,
                 "utt_" + System.nanoTime()
         );
     }
 
     // 20 Tanda sama dengan﻿ AUDIO MP3 20 Tanda sama dengan﻿
 
     private void initializeSoundPool() {
         AudioAttributes attributes = new AudioAttributes.Builder()
                 .setUsage(AudioAttributes.USAGE_GAME)
                 .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                 .build();
 
         soundPool = new SoundPool.Builder()
                 .setMaxStreams(6)
                 .setAudioAttributes(attributes)
                 .build();
 
         soundPool.setOnLoadCompleteListener(
                 new SoundPool.OnLoadCompleteListener() {
                     @Override
                     public void onLoadComplete(
                             SoundPool pool,
                             int sampleId,
                             int status
                     ) {
                         if (status != 0) return;
 
                         if (sampleId == whistleSound) {
                             whistleLoaded = true;
 
                             if (pendingWhistle) {
                                 pendingWhistle = false;
                                 playWhistle();
                             }
 
                         } else if (sampleId == stepSound) {
                             stepLoaded = true;
 
                         } else if (sampleId == kickSound) {
                             kickLoaded = true;
 
                         } else if (sampleId == saveSound) {
                             saveLoaded = true;
 
                         } else if (sampleId == goalSound) {
                             goalLoaded = true;
 
                         } else if (sampleId == errorSound) {
                             errorLoaded = true;
                         }
                     }
                 }
         );
 
         whistleSound = soundPool.load(this, R.raw.whistle, 1);
         stepSound = soundPool.load(this, R.raw.step, 1);
         kickSound = soundPool.load(this, R.raw.kick, 1);
         saveSound = soundPool.load(this, R.raw.save, 1);
         goalSound = soundPool.load(this, R.raw.goal, 1);
         errorSound = soundPool.load(this, R.raw.error, 1);
     }
 
     private void playWhistle() {
         if (soundPool == null) return;
 
         if (!whistleLoaded) {
             pendingWhistle = true;
             return;
         }
 
         soundPool.play(whistleSound, 1f, 1f, 1, 0, 1f);
     }
 
     private void playStep() {
         if (soundPool != null && stepLoaded) {
             soundPool.play(stepSound, 1f, 1f, 1, 0, 1f);
         }
     }
 
     private void playKick() {
         if (soundPool != null && kickLoaded) {
             soundPool.play(kickSound, 1f, 1f, 1, 0, 1f);
         }
     }
 
     private void playSave() {
         if (soundPool != null && saveLoaded) {
             soundPool.play(saveSound, 1f, 1f, 1, 0, 1f);
         }
     }
 
     private void playGoal() {
         if (soundPool != null && goalLoaded) {
             soundPool.play(goalSound, 1f, 1f, 1, 0, 1f);
         }
     }
 
     private void playError() {
         if (soundPool != null && errorLoaded) {
             soundPool.play(errorSound, 1f, 1f, 1, 0, 1f);
         }
     }
 
     @Override
     protected void onDestroy() {
         handler.removeCallbacksAndMessages(null);
 
         if (soundPool != null) {
             soundPool.release();
             soundPool = null;
         }
 
         if (tts != null) {
             try {
                 tts.stop();
                 tts.shutdown();
             } catch (Exception ignored) {
             }
         }
 
         super.onDestroy();
     }
 }
