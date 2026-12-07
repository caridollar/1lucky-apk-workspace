package com.contoh.aplikasiku;

import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
    private boolean isInTtsMenu = false;

    private GestureDetector gestureDetector;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final ExecutorService synthExecutor = Executors.newCachedThreadPool();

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
            playSynthGoal();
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
        rootLayout.setContentDescription(
                "Game audio penalti. Geser kiri atau kanan untuk menepis, ketuk sekali untuk tengah, " +
                "geser atas untuk menu pilihan TTS, geser bawah untuk pengaturan TTS sistem."
        );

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

        // Tes suara peluit synthesizer saat masuk
        playSynthWhistle();
        initTextToSpeech(null, true, false);
    }

    private void initTextToSpeech(final String preferredEnginePackage, final boolean autoStartGame, final boolean announceSelection) {
        isTtsReady = false;
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Exception ignored) {
            }
            tts = null;
        }

        TextToSpeech.OnInitListener initListener = new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status != TextToSpeech.SUCCESS || tts == null) {
                    isTtsReady = false;
                    playSynthError();
                    return;
                }

                loadEnginesList();
                configureTtsLanguage();
                isTtsReady = true;

                if (pendingSpeech != null) {
                    String toSay = pendingSpeech;
                    pendingSpeech = null;
                    speak(toSay);
                } else if (announceSelection) {
                    String label = getEngineLabelAt(menuEngineIndex);
                    speak("Dipilih " + label + ". Tes suara satu dua tiga. Ketuk dua kali untuk kembali.");
                } else if (autoStartGame) {
                    startNewGame();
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
            String defaultPkg = tts.getDefaultEngine();
            for (int i = 0; i < availableEngines.size(); i++) {
                if (availableEngines.get(i).name.equals(defaultPkg)) {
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
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            res = tts.setLanguage(new Locale("id"));
        }
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault());
        }

        tts.setSpeechRate(1.05f);
        tts.setPitch(1.0f);
    }

    private String getEngineLabelAt(int index) {
        if (availableEngines.isEmpty() || index < 0 || index >= availableEngines.size()) {
            return "mesin bawaan";
        }
        TextToSpeech.EngineInfo info = availableEngines.get(index);
        if (info.label != null && !info.label.trim().isEmpty()) {
            return info.label.trim();
        }
        return info.name;
    }

    private void enterTtsMenu() {
        // Jeda timer ronde sementara saat membuka menu TTS
        handler.removeCallbacks(reactionTimeoutRunnable);
        handler.removeCallbacks(startShotRunnable);
        handler.removeCallbacks(nextRoundRunnable);
        isWaitingForSave = false;

        if (availableEngines.isEmpty() && tts != null && tts.getEngines() != null) {
            availableEngines.addAll(tts.getEngines());
        }

        isInTtsMenu = true;
        playSynthClick();

        if (availableEngines.isEmpty()) {
            speak("Tidak ada daftar mesin TTS terdeteksi. Geser ke bawah untuk membuka pengaturan TTS Android.");
            return;
        }

        menuEngineIndex = Math.max(0, Math.min(menuEngineIndex, availableEngines.size() - 1));
        StringBuilder sb = new StringBuilder();
        sb.append("Menu pilihan suara TTS. Ada ").append(availableEngines.size()).append(" mesin terdeteksi: ");
        for (int i = 0; i < availableEngines.size(); i++) {
            sb.append(i + 1).append(", ").append(getEngineLabelAt(i));
            if (i < availableEngines.size() - 1) {
                sb.append(". ");
            }
        }
        sb.append(". Saat ini di nomor ").append(menuEngineIndex + 1).append(", ").append(getEngineLabelAt(menuEngineIndex)).append(". ");
        sb.append("Geser kanan untuk berikutnya, geser kiri untuk sebelumnya, ketuk sekali untuk memakai, ketuk dua kali untuk keluar.");
        speak(sb.toString());
    }

    private void navigateTtsMenu(int delta) {
        if (availableEngines.isEmpty()) {
            speak("Daftar mesin TTS kosong. Geser ke bawah untuk membuka pengaturan TTS Android.");
            return;
        }
        playSynthClick();
        int size = availableEngines.size();
        menuEngineIndex = (menuEngineIndex + delta + size) % size;
        speak("Nomor " + (menuEngineIndex + 1) + ": " + getEngineLabelAt(menuEngineIndex) + ". Ketuk sekali untuk memilih.");
    }

    private void applySelectedTtsEngine() {
        if (availableEngines.isEmpty()) {
            openSystemTtsSettings();
            return;
        }
        playSynthSave();
        activeEngineIndex = menuEngineIndex;
        TextToSpeech.EngineInfo selected = availableEngines.get(activeEngineIndex);
        initTextToSpeech(selected.name, false, true);
    }

    private void exitTtsMenu() {
        isInTtsMenu = false;
        playSynthClick();

        if (!isGameActive) {
            speak("Keluar dari menu TTS. Ketuk layar untuk memulai permainan.");
            return;
        }

        speak("Melanjutkan ronde " + currentRound + ". Bersiap...");
        handler.postDelayed(startShotRunnable, 1400L);
    }

    private void openSystemTtsSettings() {
        playSynthClick();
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
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private static final int SWIPE_THRESHOLD = 80;
            private static final int SWIPE_VELOCITY_THRESHOLD = 80;

            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (isInTtsMenu) {
                    applySelectedTtsEngine();
                    return true;
                }
                if (!isGameActive) {
                    startNewGame();
                    return true;
                }
                handlePlayerMove("tengah");
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (isInTtsMenu) {
                    exitTtsMenu();
                    return true;
                }
                if (!isGameActive) {
                    startNewGame();
                    return true;
                }
                playSynthClick();
                String statusInfo = "Ronde " + currentRound + " dari " + TOTAL_ROUNDS + ". " +
                        formatScore() + ". Suara aktif: " + getEngineLabelAt(activeEngineIndex) + ". " +
                        "Geser kiri, geser kanan, ketuk sekali tengah, geser atas menu TTS.";
                speak(statusInfo);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                isInTtsMenu = false;
                handler.removeCallbacksAndMessages(null);
                isGameActive = false;
                isWaitingForSave = false;
                playSynthError();
                speak("Permainan direset. Ketuk layar untuk mulai baru, atau geser atas untuk menu TTS.");
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;

                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();

                if (Math.abs(diffX) > Math.abs(diffY)
                        && Math.abs(diffX) > SWIPE_THRESHOLD
                        && Math.abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {

                    if (isInTtsMenu) {
                        if (diffX > 0) {
                            navigateTtsMenu(1);
                        } else {
                            navigateTtsMenu(-1);
                        }
                        return true;
                    }

                    if (!isGameActive) {
                        startNewGame();
                        return true;
                    }

                    if (diffX < 0) {
                        handlePlayerMove("kiri");
                    } else {
                        handlePlayerMove("kanan");
                    }
                    return true;
                }

                if (Math.abs(diffY) > Math.abs(diffX)
                        && Math.abs(diffY) > SWIPE_THRESHOLD
                        && Math.abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {

                    if (diffY < 0) {
                        // Geser ke atas -> buka menu pilihan TTS
                        enterTtsMenu();
                    } else {
                        // Geser ke bawah -> buka pengaturan TTS sistem
                        openSystemTtsSettings();
                    }
                    return true;
                }

                return false;
            }
        });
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

        playSynthWhistle();
        speak(
                "Mulai Penalti Audio! " + TOTAL_ROUNDS + " ronde. " +
                "Geser kiri atau kanan, ketuk sekali tengah. Geser atas untuk menu pilihan TTS. Bersiap!"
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

        playSynthStep();
        speak("Ronde " + currentRound + ". Ancang-ancang...");

        handler.postDelayed(startShotRunnable, 1400L);
    }

    private void triggerShot() {
        if (!isGameActive || isInTtsMenu) return;

        isWaitingForSave = true;
        hasRespondedThisRound = false;

        playSynthKick();
        speak("Tendang!");
        handler.removeCallbacks(reactionTimeoutRunnable);
        handler.postDelayed(reactionTimeoutRunnable, REACTION_WINDOW_MS);
    }

    private void handlePlayerMove(String playerDirection) {
        if (!isGameActive || isInTtsMenu) return;

        if (!isWaitingForSave) {
            playSynthError();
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
            playSynthSave();
            speak("Tepis! Berhasil ke " + playerDirection + "! " + formatScore());
        } else {
            goalsConceded++;
            playSynthGoal();
            speak("Gol! Ke " + playerDirection + ", bola ke " + targetDirection + ". " + formatScore());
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

        playSynthWhistle();
        String verdict;
        if (savesCount >= 4) {
            verdict = "Luar biasa! Penjaga gawang tangguh!";
        } else if (savesCount >= 2) {
            verdict = "Cukup bagus!";
        } else {
            verdict = "Ayo coba lagi!";
        }

        speak("Selesai! " + formatScore() + ". " + verdict + " Ketuk layar untuk main lagi.");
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
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "utt_" + System.nanoTime());
    }

    // ==================== AUDIO SYNTHESIZER (MODE_STATIC) ====================

    private void playSynthWhistle() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int durationMs = 360;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];

                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = envelope(i, numSamples, 15, 45);
                    double trill = Math.sin(2.0 * Math.PI * 36.0 * t) * 200.0;
                    double sample = Math.sin(2.0 * Math.PI * (2600.0 + trill) * t) * env * 0.7;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                playStaticPcm(pcm, sampleRate, durationMs);
            }
        });
    }

    private void playSynthStep() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int durationMs = 110;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];

                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = envelope(i, numSamples, 6, 20);
                    double sample = Math.sin(2.0 * Math.PI * 140.0 * t) * env * 0.75;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                playStaticPcm(pcm, sampleRate, durationMs);
            }
        });
    }

    private void playSynthKick() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int durationMs = 220;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double phase = 0.0;

                for (int i = 0; i < numSamples; i++) {
                    double progress = (double) i / numSamples;
                    double freq = 360.0 * Math.pow(60.0 / 360.0, progress);
                    phase += (2.0 * Math.PI * freq) / sampleRate;
                    double env = Math.pow(1.0 - progress, 1.3);
                    double sample = Math.sin(phase) * env * 0.9;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                playStaticPcm(pcm, sampleRate, durationMs);
            }
        });
    }

    private void playSynthSave() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                double[] freqs = {523.25, 659.25, 783.99, 1046.50};
                int noteMs = 90;
                int durationMs = noteMs * freqs.length;
                int totalSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[totalSamples];

                int samplesPerNote = totalSamples / freqs.length;
                for (int n = 0; n < freqs.length; n++) {
                    for (int i = 0; i < samplesPerNote; i++) {
                        int idx = n * samplesPerNote + i;
                        if (idx >= totalSamples) break;
                        double t = (double) i / sampleRate;
                        double env = envelope(i, samplesPerNote, 5, 18);
                        double sample = Math.sin(2.0 * Math.PI * freqs[n] * t) * env * 0.75;
                        pcm[idx] = (short) (sample * Short.MAX_VALUE);
                    }
                }
                playStaticPcm(pcm, sampleRate, durationMs);
            }
        });
    }

    private void playSynthGoal() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int durationMs = 380;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double phase = 0.0;

                for (int i = 0; i < numSamples; i++) {
                    double progress = (double) i / numSamples;
                    double freq = 250.0 - (140.0 * progress);
                    phase += (2.0 * Math.PI * freq) / sampleRate;
                    double env = envelope(i, numSamples, 10, 45);
                    double saw = 2.0 * ((phase / (2.0 * Math.PI)) % 1.0) - 1.0;
                    double sample = (0.55 * Math.sin(phase) + 0.45 * saw) * env * 0.7;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                playStaticPcm(pcm, sampleRate, durationMs);
            }
        });
    }

    private void playSynthClick() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int durationMs = 60;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = 1.0 - ((double) i / numSamples);
                    pcm[i] = (short) (Math.sin(2.0 * Math.PI * 920.0 * t) * env * 0.65 * Short.MAX_VALUE);
                }
                playStaticPcm(pcm, sampleRate, durationMs);
            }
        });
    }

    private void playSynthError() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int durationMs = 190;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = envelope(i, numSamples, 6, 25);
                    pcm[i] = (short) (Math.sin(2.0 * Math.PI * 170.0 * t) * env * 0.75 * Short.MAX_VALUE);
                }
                playStaticPcm(pcm, sampleRate, durationMs);
            }
        });
    }

    private double envelope(int index, int total, int attackSamples, int releaseSamples) {
        double env = 1.0;
        if (index < attackSamples && attackSamples > 0) {
            env = (double) index / attackSamples;
        }
        int remaining = total - index;
        if (remaining < releaseSamples && releaseSamples > 0) {
            env = Math.min(env, (double) remaining / releaseSamples);
        }
        return Math.max(0.0, env);
    }

    private void playStaticPcm(short[] pcm, int sampleRate, int durationMs) {
        if (pcm == null || pcm.length == 0) return;

        AudioTrack track = null;
        try {
            int byteLength = pcm.length * 2;
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();

            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build();

            track = new AudioTrack(
                    attrs,
                    format,
                    byteLength,
                    AudioTrack.MODE_STATIC,
                    AudioManager.AUDIO_SESSION_ID_GENERATE
            );

            track.write(pcm, 0, pcm.length);
            track.setVolume(AudioTrack.getMaxVolume());
            track.play();

            Thread.sleep(durationMs + 40L);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
        } finally {
            if (track != null) {
                try {
                    track.stop();
                    track.release();
                } catch (Exception ignored) {
                }
            }
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        synthExecutor.shutdownNow();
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
