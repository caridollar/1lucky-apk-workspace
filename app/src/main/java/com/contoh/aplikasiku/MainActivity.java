package com.contoh.aplikasiku;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;
import java.util.Random;

public class MainActivity extends AppCompatActivity {

    private static final int TOTAL_ROUNDS = 5;
    private static final long REACTION_WINDOW_MS = 2800L; // Waktu reaksi pemain (ms)
    private static final long NEXT_ROUND_DELAY_MS = 2400L;

    private TextToSpeech tts;
    private boolean isTtsReady = false;
    private String pendingSpeech = null;

    private GestureDetector gestureDetector;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();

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
            speak("Terlambat! Gol! Penendang mengarah ke " + targetDirection + ". " + formatScore());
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Jaga layar tetap menyala saat bermain
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // Buat root layout tanpa XML
        FrameLayout rootLayout = new FrameLayout(this);
        rootLayout.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));
        rootLayout.setBackgroundColor(0xFF0A2E1A); // Hijau gelap
        rootLayout.setContentDescription(
                "Game audio sepak bola penalti. Geser kiri untuk kiri, geser kanan untuk kanan, " +
                "ketuk sekali untuk tengah, ketuk dua kali untuk mengulang info."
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
        initTextToSpeech();
    }

    private void initTextToSpeech() {
        tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
            @Override
            public void onInit(int status) {
                if (status == TextToSpeech.SUCCESS) {
                    Locale indo = new Locale("id", "ID");
                    int result = tts.setLanguage(indo);
                    if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                        result = tts.setLanguage(new Locale("id"));
                    }

                    if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                        isTtsReady = false;
                        return;
                    }

                    tts.setSpeechRate(1.05f);
                    tts.setPitch(1.0f);
                    isTtsReady = true;

                    if (pendingSpeech != null) {
                        String textToSay = pendingSpeech;
                        pendingSpeech = null;
                        speak(textToSay);
                    } else {
                        startNewGame();
                    }
                }
            }
        });
    }

    private void setupGestureDetector() {
        gestureDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            private static final int SWIPE_THRESHOLD = 90;
            private static final int SWIPE_VELOCITY_THRESHOLD = 90;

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
                String statusInfo = "Tendangan ke " + currentRound + " dari " + TOTAL_ROUNDS + ". " +
                        formatScore() + ". " +
                        "Geser kiri untuk kiri, geser kanan untuk kanan, ketuk sekali untuk tengah.";
                speak(statusInfo);
                return true;
            }

            @Override
            public void onLongPress(MotionEvent e) {
                handler.removeCallbacksAndMessages(null);
                isGameActive = false;
                isWaitingForSave = false;
                speak("Permainan direset. Ketuk layar kapan saja untuk mulai dari awal.");
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                if (e1 == null || e2 == null) return false;

                float diffX = e2.getX() - e1.getX();
                float diffY = e2.getY() - e1.getY();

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

        speak(
                "Selamat datang di Penalti Audio! Anda adalah penjaga gawang dalam " + TOTAL_ROUNDS + " tendangan. " +
                "Geser kiri untuk menepis ke kiri, geser kanan untuk ke kanan, ketuk sekali untuk ke tengah. " +
                "Ketuk dua kali untuk mengulang info. Bersiap!"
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

        speak("Tendangan ke " + currentRound + ". Penendang mengambil ancang-ancang...");

        handler.postDelayed(startShotRunnable, 1300L);
    }

    private void triggerShot() {
        if (!isGameActive) return;

        isWaitingForSave = true;
        hasRespondedThisRound = false;

        speak("Bola ditendang! Tepislah!");
        handler.removeCallbacks(reactionTimeoutRunnable);
        handler.postDelayed(reactionTimeoutRunnable, REACTION_WINDOW_MS);
    }

    private void handlePlayerMove(String playerDirection) {
        if (!isGameActive) return;

        if (!isWaitingForSave) {
            speak("Terlalu cepat! Tunggu aba-aba bola ditendang.");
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
            speak("Tepis! Penyelamatan luar biasa ke arah " + playerDirection + "! " + formatScore());
        } else {
            goalsConceded++;
            speak("Gol! Anda melompat ke " + playerDirection + ", sedangkan bola masuk ke " + targetDirection + ". " + formatScore());
        }

        scheduleNextRound();
    }

    private void scheduleNextRound() {
        handler.removeCallbacks(nextRoundRunnable);
        handler.postDelayed(nextRoundRunnable, NEXT_ROUND_DELAY_MS);
    }

    private final Runnable nextRoundRunnable = new Runnable() {
        @Override
        public void run() {
            nextRound();
        }
    };

    private void finishGame() {
        isGameActive = false;
        isWaitingForSave = false;
        handler.removeCallbacksAndMessages(null);

        String verdict;
        if (savesCount >= 4) {
            verdict = "Luar biasa! Anda pahlawan di bawah mistar gawang!";
        } else if (savesCount >= 2) {
            verdict = "Permainan yang cukup solid!";
        } else {
            verdict = "Jangan menyerah, latihan lagi pasti makin jago!";
        }

        speak(
                "Pertandingan selesai! " + formatScore() + ". " + verdict +
                " Ketuk layar untuk bermain lagi."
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
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "utterance_" + System.currentTimeMillis());
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}
