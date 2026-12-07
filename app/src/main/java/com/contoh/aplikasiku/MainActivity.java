package com.contoh.aplikasiku;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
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
    private int currentEngineIndex = 0;

    private GestureDetector gestureDetector;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final ExecutorService synthExecutor = Executors.newSingleThreadExecutor();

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
            if (!isGameActive || !isWaitingForSave || hasRespondedThisRound) return;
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
            if (!isGameActive) return;
            triggerShot();
        }
    };

    private final Runnable nextRoundRunnable = new Runnable() {
        @Override
        public void run() {
            nextRound();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout rootLayout = new FrameLayout(this);
        rootLayout.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        rootLayout.setBackgroundColor(0xFF0A2E1A);
        rootLayout.setContentDescription(
                "Game audio penalti. Geser kiri untuk kiri, geser kanan untuk kanan, " +
                "ketuk sekali untuk tengah, ketuk dua kali untuk status, geser atas untuk ganti suara TTS."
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

        // Tes bunyi synthesizer saat aplikasi dibuka
        playSynthWhistle();
        initTextToSpeech(null, true);
    }

    private void initTextToSpeech(final String preferredEnginePackage, final boolean autoStartGame) {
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

                // Ambil daftar engine TTS yang tersedia di perangkat
                if (availableEngines.isEmpty()) {
                    List<TextToSpeech.EngineInfo> engines = tts.getEngines();
                    if (engines != null && !engines.isEmpty()) {
                        availableEngines.addAll(engines);
                        String defaultPkg = tts.getDefaultEngine();
                        for (int i = 0; i < availableEngines.size(); i++) {
                            if (availableEngines.get(i).name.equals(defaultPkg)) {
                                currentEngineIndex = i;
                                break;
                            }
                        }
                    }
                }

                configureTtsLanguageAndVoice();

                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                    }

                    @Override
                    public void onError(String utteranceId) {
                    }
                });

                isTtsReady = true;

                if (pendingSpeech != null) {
                    String toSay = pendingSpeech;
                    pendingSpeech = null;
                    speak(toSay);
                } else if (autoStartGame) {
                    startNewGame();
                } else {
                    String engineLabel = getCurrentEngineLabel();
                    speak("Suara TTS diganti ke " + engineLabel + ". Geser ke atas lagi untuk mengganti suara.");
                }
            }
        };

        if (preferredEnginePackage != null && !preferredEnginePackage.isEmpty()) {
            tts = new TextToSpeech(this, initListener, preferredEnginePackage);
        } else {
            tts = new TextToSpeech(this, initListener);
        }
    }

    private void configureTtsLanguageAndVoice() {
        if (tts == null) return;

        Locale indoId = new Locale("id", "ID");
        int res = tts.setLanguage(indoId);
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            res = tts.setLanguage(new Locale("id"));
        }
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Fallback ke bahasa default engine agar tetap bersuara
            tts.setLanguage(Locale.getDefault());
        }

        tts.setSpeechRate(1.05f);
        tts.setPitch(1.0f);
    }

    private void cycleTtsEngine() {
        playSynthClick();

        if (availableEngines.isEmpty()) {
            // Coba ambil engine lewat TTS sementara jika belum terisi
            if (tts != null && tts.getEngines() != null) {
                availableEngines.addAll(tts.getEngines());
            }
        }

        if (availableEngines.size() <= 1) {
            speak("Hanya ada satu mesin TTS di perangkat ini. Pastikan paket suara Bahasa Indonesia terpasang di pengaturan TTS Android.");
            return;
        }

        currentEngineIndex = (currentEngineIndex + 1) % availableEngines.size();
        TextToSpeech.EngineInfo nextEngine = availableEngines.get(currentEngineIndex);
        initTextToSpeech(nextEngine.name, false);
    }

    private String getCurrentEngineLabel() {
        if (availableEngines.isEmpty() || currentEngineIndex < 0 || currentEngineIndex >= availableEngines.size()) {
            return "bawaan";
        }
        TextToSpeech.EngineInfo info = availableEngines.get(currentEngineIndex);
        if (info.label != null && !info.label.trim().isEmpty()) {
            return info.label;
        }
        return info.name;
    }

    private void setupGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private static final int SWIPE_THRESHOLD = 85;
            private static final int SWIPE_VELOCITY_THRESHOLD = 85;

            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (!isGameActive) {
                    startNewGame();
                    return true;
                }
                handlePlayerMove("tengah");
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (!isGameActive) {
                    startNewGame();
                    return true;
                }
                playSynthClick();
                String statusInfo = "Ronde " + currentRound + " dari " + TOTAL_ROUNDS + ". " +
                        formatScore() + ". Mesin suara: " + getCurrentEngineLabel() + ". " +
                        "Geser kiri, geser kanan, ketuk sekali tengah, geser atas ganti suara.";
                speak(statusInfo);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                handler.removeCallbacksAndMessages(null);
                isGameActive = false;
                isWaitingForSave = false;
                playSynthError();
                speak("Permainan direset. Ketuk layar untuk mulai lagi, atau geser ke atas untuk ganti suara TTS.");
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;

                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();

                // Swipe horizontal -> Kiri / Kanan
                if (Math.abs(diffX) > Math.abs(diffY)
                        && Math.abs(diffX) > SWIPE_THRESHOLD
                        && Math.abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {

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

                // Swipe ke atas -> Ganti mesin TTS
                if (Math.abs(diffY) > Math.abs(diffX)
                        && diffY < -SWIPE_THRESHOLD
                        && Math.abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                    cycleTtsEngine();
                    return true;
                }

                return false;
            }
        });
    }

    private void startNewGame() {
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
                "Geser kiri atau kanan, ketuk sekali tengah. Geser atas untuk ganti suara TTS. Bersiap!"
        );

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (isGameActive) {
                    nextRound();
                }
            }
        }, 4200L);
    }

    private void nextRound() {
        if (!isGameActive) return;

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
        if (!isGameActive) return;

        isWaitingForSave = true;
        hasRespondedThisRound = false;

        playSynthKick();
        speak("Tendang!");
        handler.removeCallbacks(reactionTimeoutRunnable);
        handler.postDelayed(reactionTimeoutRunnable, REACTION_WINDOW_MS);
    }

    private void handlePlayerMove(String playerDirection) {
        if (!isGameActive) return;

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

    // ==================== AUDIO SYNTHESIZER (AudioTrack PCM) ====================

    private void playSynthWhistle() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                // Suara peluit: getaran FM / trilled tone ~2600 Hz selama 320 ms
                int sampleRate = 22050;
                int durationMs = 320;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];

                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = envelope(i, numSamples, 15, 40);
                    double trill = Math.sin(2.0 * Math.PI * 38.0 * t) * 180.0;
                    double sample = Math.sin(2.0 * Math.PI * (2550.0 + trill) * t) * env * 0.45;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                writePcmToTrack(pcm, sampleRate);
            }
        });
    }

    private void playSynthStep() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                // Langkah ancang-ancang: bunyi pendek rendah 130 Hz selama 80 ms
                int sampleRate = 22050;
                int durationMs = 80;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];

                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = envelope(i, numSamples, 5, 15);
                    double sample = Math.sin(2.0 * Math.PI * 130.0 * t) * env * 0.5;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                writePcmToTrack(pcm, sampleRate);
            }
        });
    }

    private void playSynthKick() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                // Tendangan bola: pitch sweep turun 340 Hz -> 65 Hz selama 180 ms
                int sampleRate = 22050;
                int durationMs = 180;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double phase = 0.0;

                for (int i = 0; i < numSamples; i++) {
                    double progress = (double) i / numSamples;
                    double freq = 340.0 * Math.pow(65.0 / 340.0, progress);
                    phase += (2.0 * Math.PI * freq) / sampleRate;
                    double env = Math.pow(1.0 - progress, 1.5);
                    double sample = Math.sin(phase) * env * 0.75;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                writePcmToTrack(pcm, sampleRate);
            }
        });
    }

    private void playSynthSave() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                // Tepisan sukses: arpeggio naik C5 -> E5 -> G5
                int sampleRate = 22050;
                double[] freqs = {523.25, 659.25, 783.99};
                int noteMs = 95;
                int totalSamples = (sampleRate * noteMs * freqs.length) / 1000;
                short[] pcm = new short[totalSamples];

                int samplesPerNote = totalSamples / freqs.length;
                for (int n = 0; n < freqs.length; n++) {
                    for (int i = 0; i < samplesPerNote; i++) {
                        int idx = n * samplesPerNote + i;
                        if (idx >= totalSamples) break;
                        double t = (double) i / sampleRate;
                        double env = envelope(i, samplesPerNote, 5, 20);
                        double sample = Math.sin(2.0 * Math.PI * freqs[n] * t) * env * 0.55;
                        pcm[idx] = (short) (sample * Short.MAX_VALUE);
                    }
                }
                writePcmToTrack(pcm, sampleRate);
            }
        });
    }

    private void playSynthGoal() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                // Gol: nada turun rendah 240 Hz -> 110 Hz selama 340 ms
                int sampleRate = 22050;
                int durationMs = 340;
                int numSamples = (sampleRate * durationMs) / 1000;
                short[] pcm = new short[numSamples];
                double phase = 0.0;

                for (int i = 0; i < numSamples; i++) {
                    double progress = (double) i / numSamples;
                    double freq = 240.0 - (130.0 * progress);
                    phase += (2.0 * Math.PI * freq) / sampleRate;
                    double env = envelope(i, numSamples, 10, 40);
                    double saw = 2.0 * ((phase / (2.0 * Math.PI)) % 1.0) - 1.0;
                    double sample = (0.6 * Math.sin(phase) + 0.4 * saw) * env * 0.5;
                    pcm[i] = (short) (sample * Short.MAX_VALUE);
                }
                writePcmToTrack(pcm, sampleRate);
            }
        });
    }

    private void playSynthClick() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int numSamples = (sampleRate * 45) / 1000;
                short[] pcm = new short[numSamples];
                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = 1.0 - ((double) i / numSamples);
                    pcm[i] = (short) (Math.sin(2.0 * Math.PI * 880.0 * t) * env * 0.35 * Short.MAX_VALUE);
                }
                writePcmToTrack(pcm, sampleRate);
            }
        });
    }

    private void playSynthError() {
        synthExecutor.execute(new Runnable() {
            @Override
            public void run() {
                int sampleRate = 22050;
                int numSamples = (sampleRate * 160) / 1000;
                short[] pcm = new short[numSamples];
                for (int i = 0; i < numSamples; i++) {
                    double t = (double) i / sampleRate;
                    double env = envelope(i, numSamples, 5, 20);
                    pcm[i] = (short) (Math.sin(2.0 * Math.PI * 165.0 * t) * env * 0.5 * Short.MAX_VALUE);
                }
                writePcmToTrack(pcm, sampleRate);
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

    private void writePcmToTrack(short[] pcm, int sampleRate) {
        if (pcm == null || pcm.length == 0) return;

        AudioTrack track = null;
        try {
            int minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
            );
            int bufferSize = Math.max(minBuf, pcm.length * 2);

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
                    bufferSize,
                    AudioTrack.MODE_STREAM,
                    android.media.AudioManager.AUDIO_SESSION_ID_GENERATE
            );

            track.play();
            track.write(pcm, 0, pcm.length);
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
