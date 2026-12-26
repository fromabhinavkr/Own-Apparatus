package com.abhinav.ownapp;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Standalone Realistic Checkers (Draughts) Engine & Renderer with Mitered Hardwood Board, Stacked 3D Men/Kings & Official Rules. */
@SuppressWarnings("SpellCheckingInspection")
public class CheckersGameEngine {

    public interface Callback {
        void onPlayWoodMove(); void onPlayCapture(); void onPlayKing(); void onPlayWin();
        void onVibrate(int ms); void onSpawnParticles(float x, float y, int color);
        void onGameOver(String title, String scoreText, boolean victory); void onRequestInvalidate();
    }

    private static final class Move {
        final int fr, fc, tr, tc, capR, capC; final boolean isCapture;
        Move(int fr, int fc, int tr, int tc, int capR, int capC) {
            this.fr = fr; this.fc = fc; this.tr = tr; this.tc = tc;
            this.capR = capR; this.capC = capC; this.isCapture = (capR >= 0 && capC >= 0);
        }
    }

    private static final float FRAME_FRAC = 0.064f;
    private static final int DRAW_NO_PROGRESS_LIMIT = 40;

    private final float dp; private final Callback callback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int themeMode = 1, colCard = 0xFF242730, colCardBorder = 0xFF333846, colTextPrimary = Color.WHITE;
    private int colTextSecondary = 0xFFA0A9BC, colDarkPill = 0xFF171A22, colPillTile = 0xFFDCE4FF;
    private int colToastBg = 0xDD1E232E, colToastText = 0xFFDCE4FF;

    private final RectF boardRect = new RectF(), scoreRect = new RectF(), tmpRect = new RectF(); private final Rect srcRect = new Rect();
    private Bitmap boardCache; private int cachedBoardPx = -1, cachedPiecePx = -1;
    private final Bitmap[] pieceCache = new Bitmap[4]; // 0=Dark Man, 1=Light Man, 2=Dark King, 3=Light King

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG), textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Board state: 0=empty, +1=Bottom Man, +2=Bottom King, -1=Top Man, -2=Top King
    // Dark men always move first; on following games players alternate Dark and Light sets.
    private final int[][] board = new int[8][8];
    private final List<Move> legalMoves = new ArrayList<>(), selectedMoves = new ArrayList<>();
    private final Map<String, Integer> positionCounts = new HashMap<>();

    private boolean vsComputer = true, bottomIsDark = true, bottomTurn = true, computerThinking, gameOver, alternateNextStart;
    private int bottomCount = 12, topCount = 12, noProgressMoves;
    private int selR = -1, selC = -1, chainR = -1, chainC = -1, lastFR = -1, lastFC = -1, lastTR = -1, lastTC = -1;
    private float animProgress = 1f, hintPulse, toastTimer;
    private int animPiece, animFR, animFC, animTR, animTC; private boolean animWasCapture;
    private String toastText = ""; private volatile int sessionId;

    public CheckersGameEngine(float dp, Callback callback) {
        this.dp = dp; this.callback = callback;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    public void setThemeColors(int themeMode, int card, int border, int textPrimary, int textSecondary,
                               int darkPill, int pillTile, int toastBg, int toastText) {
        this.themeMode = themeMode; this.colCard = card; this.colCardBorder = border; this.colTextPrimary = textPrimary;
        this.colTextSecondary = textSecondary; this.colDarkPill = darkPill; this.colPillTile = pillTile;
        this.colToastBg = toastBg; this.colToastText = toastText;
    }

    public void setVsComputer(boolean vsComputer) {
        if (this.vsComputer != vsComputer) { this.vsComputer = vsComputer; alternateNextStart = false; bottomIsDark = true; }
    }

    public void setLayout(RectF board, RectF score) {
        if (board == null || score == null || board.width() <= 1f || board.height() <= 1f) return;
        boardRect.set(board); scoreRect.set(score);
        int bPx = Math.max(128, Math.round(boardRect.width()));
        if (Math.abs(bPx - cachedBoardPx) > 4) rebuildBoardCache(bPx);
        int pPx = Math.max(44, Math.round((boardRect.width() * (1f - FRAME_FRAC * 2f)) / 8f));
        if (Math.abs(pPx - cachedPiecePx) > 3) rebuildPieceCaches(pPx);
    }

    public void start() {
        sessionId++; mainHandler.removeCallbacksAndMessages(null);
        // Official Rule: Players alternate Dark/Light in following games; Dark always moves first
        if (alternateNextStart) { bottomIsDark = !bottomIsDark; alternateNextStart = false; } else bottomIsDark = true;
        gameOver = false; bottomTurn = bottomIsDark; computerThinking = false; noProgressMoves = 0;
        selR = selC = chainR = chainC = lastFR = lastFC = lastTR = lastTC = -1;
        animProgress = 1f; animPiece = 0; positionCounts.clear();
        toastText = bottomIsDark ? "Dark moves first" : (vsComputer ? "Rematch: You play Light — Dark moves first" : "Rematch: Dark moves first");
        toastTimer = 2.4f;

        // Official Setup: dark corner at each player's left ((r+c)%2==1), 12 men each on first 3 rows, 2 center rows clear
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++)
            board[r][c] = ((r + c) % 2 == 1) ? (r < 3 ? -1 : (r > 4 ? 1 : 0)) : 0;

        recountAndRefreshMoves(); recordPosition();
        if (vsComputer && !bottomTurn) {
            computerThinking = true; final int runId = sessionId;
            mainHandler.postDelayed(() -> runComputerAsync(runId), 460);
        }
        callback.onRequestInvalidate();
    }

    public void cancelPending() { sessionId++; computerThinking = false; mainHandler.removeCallbacksAndMessages(null); }

    public void release() {
        cancelPending(); alternateNextStart = false;
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        boardCache = null; cachedBoardPx = -1;
        for (int i = 0; i < pieceCache.length; i++) {
            if (pieceCache[i] != null && !pieceCache[i].isRecycled()) pieceCache[i].recycle();
            pieceCache[i] = null;
        }
        cachedPiecePx = -1;
    }

    public String getHudStatusText() {
        if (computerThinking) return "Computer Thinking...";
        String bCol = bottomIsDark ? "Dark" : "Light", tCol = bottomIsDark ? "Light" : "Dark";
        String who = bottomTurn ? (bCol + "'s Turn") : (vsComputer ? "Computer's Turn" : (tCol + "'s Turn"));
        return who + "  •  " + bottomCount + ":" + topCount;
    }

    // ==================== INPUT & OFFICIAL RULES EXECUTION ====================

    public void handleTouch(float x, float y) {
        if (gameOver || computerThinking || (vsComputer && !bottomTurn)) return;
        float frame = boardRect.width() * FRAME_FRAC, inL = boardRect.left + frame, inT = boardRect.top + frame;
        float inSz = boardRect.width() - frame * 2f, sq = inSz / 8f;
        if (sq <= 0f || x < inL || x >= inL + inSz || y < inT || y >= inT + inSz) {
            if (chainR < 0) { selR = selC = -1; selectedMoves.clear(); } return;
        }
        int col = (int) ((x - inL) / sq), row = (int) ((y - inT) / sq);
        if (!inBounds(row, col)) return;

        for (int i = 0; i < selectedMoves.size(); i++) {
            Move m = selectedMoves.get(i);
            if (m.tr == row && m.tc == col) { executeMove(m); return; }
        }
        if (chainR >= 0) {
            if (row != chainR || col != chainC) { toastText = "Continue multi-jump!"; toastTimer = 1.6f; callback.onVibrate(14); }
            return;
        }
        int tapped = board[row][col];
        if ((bottomTurn && tapped > 0) || (!bottomTurn && tapped < 0)) {
            selectedMoves.clear();
            for (Move m : legalMoves) if (m.fr == row && m.fc == col) selectedMoves.add(m);
            if (!selectedMoves.isEmpty()) { selR = row; selC = col; callback.onVibrate(14); }
            else {
                selR = selC = -1;
                if (!legalMoves.isEmpty() && legalMoves.get(0).isCapture) {
                    toastText = "Jump is mandatory!"; toastTimer = 1.8f; callback.onVibrate(20);
                }
            }
        } else { selR = selC = -1; selectedMoves.clear(); }
    }

    private void executeMove(Move m) {
        int piece = board[m.fr][m.fc]; board[m.fr][m.fc] = 0;
        if (m.isCapture) { board[m.capR][m.capC] = 0; noProgressMoves = 0; positionCounts.clear(); }
        else if (Math.abs(piece) == 1) { noProgressMoves = 0; positionCounts.clear(); }
        else noProgressMoves++;

        boolean crowned = false;
        if (piece == 1 && m.tr == 0) { piece = 2; crowned = true; }
        else if (piece == -1 && m.tr == 7) { piece = -2; crowned = true; }
        board[m.tr][m.tc] = piece;

        animPiece = piece; animFR = m.fr; animFC = m.fc; animTR = m.tr; animTC = m.tc;
        animWasCapture = m.isCapture; animProgress = 0f;
        lastFR = m.fr; lastFC = m.fc; lastTR = m.tr; lastTC = m.tc;

        float frame = boardRect.width() * FRAME_FRAC, sq = (boardRect.width() - frame * 2f) / 8f;
        boolean moverIsDark = (piece > 0) == bottomIsDark;
        if (m.isCapture) {
            callback.onSpawnParticles(boardRect.left + frame + (m.capC + 0.5f) * sq, boardRect.top + frame + (m.capR + 0.5f) * sq,
                    moverIsDark ? 0xFFF5E6C8 : 0xFF6B7280);
        }
        if (crowned) {
            callback.onSpawnParticles(boardRect.left + frame + (m.tc + 0.5f) * sq, boardRect.top + frame + (m.tr + 0.5f) * sq, 0xFFFACC15);
            callback.onPlayKing(); callback.onVibrate(28);
            toastText = (moverIsDark ? "Dark" : "Light") + " King Crowned!"; toastTimer = 2.0f;
        } else if (m.isCapture) { callback.onPlayCapture(); callback.onVibrate(24); }
        else { callback.onPlayWoodMove(); callback.onVibrate(14); }

        // Official Multi-Jump Rule: continue jumping in succession on the same turn unless newly crowned on King Row
        if (m.isCapture && !crowned) {
            List<Move> nextJumps = generateCapturesForPiece(board, m.tr, m.tc);
            if (!nextJumps.isEmpty()) {
                recountPiecesOnly(); chainR = m.tr; chainC = m.tc; selR = m.tr; selC = m.tc;
                legalMoves.clear(); legalMoves.addAll(nextJumps); selectedMoves.clear(); selectedMoves.addAll(nextJumps);
                if (vsComputer && !bottomTurn) {
                    computerThinking = true; final int runId = sessionId;
                    mainHandler.postDelayed(() -> runComputerAsync(runId), 360);
                } else { toastText = "Multi-jump! Jump again"; toastTimer = 1.8f; }
                callback.onRequestInvalidate(); return;
            }
        }

        chainR = chainC = selR = selC = -1; selectedMoves.clear(); bottomTurn = !bottomTurn;
        recountAndRefreshMoves();

        if (bottomCount == 0 || topCount == 0 || legalMoves.isEmpty()) { finishGame(null); return; }
        if (recordPosition() >= 3) { finishGame("Draw (Repetition)"); return; }
        if (noProgressMoves >= DRAW_NO_PROGRESS_LIMIT) { finishGame("Draw (No Progress)"); return; }

        if (vsComputer && !bottomTurn && !gameOver) {
            computerThinking = true; final int runId = sessionId;
            mainHandler.postDelayed(() -> runComputerAsync(runId), 340);
        }
        callback.onRequestInvalidate();
    }

    private int recordPosition() {
        StringBuilder sb = new StringBuilder(34);
        sb.append(bottomTurn ? 'B' : 'T');
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if ((r + c) % 2 == 1) sb.append((char) ('2' + board[r][c]));
        String key = sb.toString();
        int cnt = positionCounts.containsKey(key) ? positionCounts.get(key) + 1 : 1;
        positionCounts.put(key, cnt); return cnt;
    }

    private void finishGame(String drawReason) {
        gameOver = true; computerThinking = false; alternateNextStart = true;
        String bCol = bottomIsDark ? "Dark" : "Light", tCol = bottomIsDark ? "Light" : "Dark";
        String title; boolean victory;
        if (drawReason != null) { title = drawReason; victory = false; }
        else {
            boolean bottomWon = !bottomTurn;
            title = bottomWon ? (bCol + " Wins!") : (vsComputer ? "Computer Wins!" : (tCol + " Wins!"));
            victory = bottomWon || !vsComputer;
        }
        String score = bCol + ": " + bottomCount + "  •  " + tCol + ": " + topCount;
        callback.onPlayWin(); callback.onGameOver(title, score, victory);
    }

    private void recountPiecesOnly() {
        bottomCount = 0; topCount = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) { if (board[r][c] > 0) bottomCount++; else if (board[r][c] < 0) topCount++; }
    }

    private void recountAndRefreshMoves() { recountPiecesOnly(); legalMoves.clear(); legalMoves.addAll(generateAllLegalMoves(board, bottomTurn)); }

    public void update(float dt) {
        dt = Math.max(0f, Math.min(dt, 0.05f));
        if (animProgress < 1f) animProgress = Math.min(1f, animProgress + dt * 5.2f);
        hintPulse += dt * 3.8f; if (toastTimer > 0f) toastTimer = Math.max(0f, toastTimer - dt);
    }

    // ==================== CHECKERS RULES & ALPHA-BETA COMPUTER AI ====================

    private void runComputerAsync(final int runId) {
        if (runId != sessionId || gameOver || bottomTurn) { computerThinking = false; return; }
        final int[][] snap = copyBoard(board); final int cR = chainR, cC = chainC;
        new Thread(() -> {
            Move best = findBestComputerMove(snap, cR, cC);
            mainHandler.post(() -> {
                computerThinking = false;
                if (runId == sessionId && !gameOver && !bottomTurn && best != null) executeMove(best);
            });
        }, "CheckersComputerAI").start();
    }

    private static Move findBestComputerMove(int[][] b, int forcedR, int forcedC) {
        List<Move> moves = (forcedR >= 0 && forcedC >= 0) ? generateCapturesForPiece(b, forcedR, forcedC) : generateAllLegalMoves(b, false);
        if (moves.isEmpty()) return null; if (moves.size() == 1) return moves.get(0);
        Random r = new Random(); Move best = moves.get(0); int bestVal = Integer.MIN_VALUE, alpha = -1_000_000, beta = 1_000_000;
        for (Move m : moves) {
            int[][] nx = copyBoard(b); boolean crowned = applyMoveOnCopy(nx, m);
            int val = (m.isCapture && !crowned && !generateCapturesForPiece(nx, m.tr, m.tc).isEmpty())
                    ? minimax(nx, 4, alpha, beta, false, m.tr, m.tc) : minimax(nx, 4, alpha, beta, true, -1, -1);
            val += r.nextInt(7) - 3;
            if (val > bestVal) { bestVal = val; best = m; }
            alpha = Math.max(alpha, bestVal);
        }
        return best;
    }

    private static int minimax(int[][] b, int depth, int alpha, int beta, boolean bToMove, int forcedR, int forcedC) {
        List<Move> moves = (forcedR >= 0 && forcedC >= 0) ? generateCapturesForPiece(b, forcedR, forcedC) : generateAllLegalMoves(b, bToMove);
        if (moves.isEmpty()) return bToMove ? (50_000 + depth * 100) : (-50_000 - depth * 100);
        if (depth == 0) return evaluateBoard(b);
        boolean max = !bToMove; int best = max ? -1_000_000 : 1_000_000;
        for (Move m : moves) {
            int[][] nx = copyBoard(b); boolean crowned = applyMoveOnCopy(nx, m);
            int ev = (m.isCapture && !crowned && !generateCapturesForPiece(nx, m.tr, m.tc).isEmpty())
                    ? minimax(nx, depth, alpha, beta, bToMove, m.tr, m.tc) : minimax(nx, depth - 1, alpha, beta, !bToMove, -1, -1);
            if (max) { if (ev > best) best = ev; if (ev > alpha) alpha = ev; } else { if (ev < best) best = ev; if (ev < beta) beta = ev; }
            if (beta <= alpha) break;
        }
        return best;
    }

    private static int evaluateBoard(int[][] b) {
        int score = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int p = b[r][c]; if (p == 0) continue;
            boolean ctr = (r >= 2 && r <= 5 && c >= 2 && c <= 5), edge = (c == 0 || c == 7);
            if (p == -1) score += 100 + r * 9 + (ctr ? 14 : 0) + (edge ? 4 : 0) + (r == 0 ? 18 : 0);
            else if (p == -2) score += 340 + (ctr ? 22 : 0) - (edge ? 8 : 0);
            else if (p == 1) score -= 100 + (7 - r) * 9 + (ctr ? 14 : 0) + (edge ? 4 : 0) + (r == 7 ? 18 : 0);
            else if (p == 2) score -= 340 + (ctr ? 22 : 0) - (edge ? 8 : 0);
        }
        return score;
    }

    private static List<Move> generateAllLegalMoves(int[][] b, boolean bottom) {
        List<Move> caps = new ArrayList<>(), quiets = new ArrayList<>();
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int p = b[r][c]; if (p == 0 || (bottom && p < 0) || (!bottom && p > 0)) continue;
            caps.addAll(generateCapturesForPiece(b, r, c));
        }
        if (!caps.isEmpty()) return caps; // Mandatory jump rule
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int p = b[r][c]; if (p == 0 || (bottom && p < 0) || (!bottom && p > 0)) continue;
            for (int[] d : getDirsForPiece(p)) { int tr = r + d[0], tc = c + d[1]; if (inBounds(tr, tc) && b[tr][tc] == 0) quiets.add(new Move(r, c, tr, tc, -1, -1)); }
        }
        return quiets;
    }

    private static List<Move> generateCapturesForPiece(int[][] b, int r, int c) {
        List<Move> out = new ArrayList<>(); int p = b[r][c]; if (p == 0) return out;
        for (int[] d : getDirsForPiece(p)) {
            int mr = r + d[0], mc = c + d[1], tr = r + d[0] * 2, tc = c + d[1] * 2;
            if (inBounds(tr, tc) && b[tr][tc] == 0 && b[mr][mc] != 0 && (b[mr][mc] > 0) != (p > 0)) out.add(new Move(r, c, tr, tc, mr, mc));
        }
        return out;
    }

    private static int[][] getDirsForPiece(int p) {
        if (Math.abs(p) == 2) return new int[][]{{-1,-1},{-1,1},{1,-1},{1,1}};
        return p > 0 ? new int[][]{{-1,-1},{-1,1}} : new int[][]{{1,-1},{1,1}};
    }

    private static boolean applyMoveOnCopy(int[][] b, Move m) {
        int p = b[m.fr][m.fc]; b[m.fr][m.fc] = 0; if (m.isCapture) b[m.capR][m.capC] = 0; boolean crowned = false;
        if (p == 1 && m.tr == 0) { p = 2; crowned = true; } else if (p == -1 && m.tr == 7) { p = -2; crowned = true; }
        b[m.tr][m.tc] = p; return crowned;
    }

    private static boolean inBounds(int r, int c) { return r >= 0 && r < 8 && c >= 0 && c < 8; }
    private static int[][] copyBoard(int[][] src) { int[][] dst = new int[8][8]; for (int r = 0; r < 8; r++) System.arraycopy(src[r], 0, dst[r], 0, 8); return dst; }
    private static int shiftRgb(int col, int d) {
        return Color.argb(255, Math.max(0, Math.min(255, Color.red(col) + d)), Math.max(0, Math.min(255, Color.green(col) + d)), Math.max(0, Math.min(255, Color.blue(col) + d)));
    }

    // ==================== REALISTIC SUNLIT MITERED HARDWOOD CHECKERBOARD ====================

    private void rebuildBoardCache(int sizePx) {
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        cachedBoardPx = sizePx; boardCache = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(boardCache); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND);

        float sz = sizePx, outerRad = sz * 0.038f, frame = sz * FRAME_FRAC;
        float inL = frame, inT = frame, inSz = sz - frame * 2f, sq = inSz / 8f, innerRad = sz * 0.012f;
        RectF full = new RectF(0f, 0f, sz, sz), play = new RectF(inL, inT, inL + inSz, inT + inSz);

        // 1. Four 45-degree mitered Burgundy Rosewood bevel rails lit from upper-left
        c.save();
        Path outerClip = new Path(); outerClip.addRoundRect(full, outerRad, outerRad, Path.Direction.CW); c.clipPath(outerClip);
        drawWoodRail(c, p, s, new float[]{0,0, sz,0, inL+inSz,inT, inL,inT},
                new LinearGradient(0, 0, sz, frame, new int[]{0xFF9E5238, 0xFF703120, 0xFF4F1F14}, null, Shader.TileMode.CLAMP), true, sz, frame);
        drawWoodRail(c, p, s, new float[]{0,0, inL,inT, inL,inT+inSz, 0,sz},
                new LinearGradient(0, 0, frame, sz, new int[]{0xFF944A32, 0xFF662A1B, 0xFF471A10}, null, Shader.TileMode.CLAMP), false, sz, frame);
        drawWoodRail(c, p, s, new float[]{sz,0, sz,sz, inL+inSz,inT+inSz, inL+inSz,inT},
                new LinearGradient(inL+inSz, 0, sz, sz, new int[]{0xFF61271A, 0xFF3E160E, 0xFF220A06}, null, Shader.TileMode.CLAMP), false, sz, frame);
        drawWoodRail(c, p, s, new float[]{0,sz, inL,inT+inSz, inL+inSz,inT+inSz, sz,sz},
                new LinearGradient(0, inT+inSz, sz, sz, new int[]{0xFF521F14, 0xFF33110B, 0xFF1A0704}, null, Shader.TileMode.CLAMP), true, sz, frame);

        s.setColor(0x99160604); s.setStrokeWidth(Math.max(1.2f, sz * 0.0026f));
        c.drawLine(0, 0, inL, inT, s); c.drawLine(sz, 0, inL + inSz, inT, s);
        c.drawLine(0, sz, inL, inT + inSz, s); c.drawLine(sz, sz, inL + inSz, inT + inSz, s);
        c.restore();

        // Outer studio bevel rim & recessed double cream-maple inlay border around the 8x8 playing grid
        s.setShader(new LinearGradient(0, 0, sz, sz, 0x88FFD9BA, 0x990F0403, Shader.TileMode.CLAMP));
        s.setStrokeWidth(Math.max(2f, sz * 0.0052f));
        c.drawRoundRect(new RectF(s.getStrokeWidth() * 0.5f, s.getStrokeWidth() * 0.5f, sz - s.getStrokeWidth() * 0.5f, sz - s.getStrokeWidth() * 0.5f), outerRad, outerRad, s);
        s.setShader(null);

        float pad1 = sz * 0.010f, pad2 = sz * 0.0042f;
        s.setColor(0xFF1C0906); s.setStrokeWidth(Math.max(2.2f, sz * 0.0058f));
        c.drawRoundRect(new RectF(inL - pad1, inT - pad1, inL + inSz + pad1, inT + inSz + pad1), innerRad + pad1, innerRad + pad1, s);
        s.setColor(0xFFF3E2C2); s.setStrokeWidth(Math.max(1.8f, sz * 0.0052f));
        c.drawRoundRect(new RectF(inL - pad2, inT - pad2, inL + inSz + pad2, inT + inSz + pad2), innerRad + pad2, innerRad + pad2, s);

        // 2. Handcrafted Cream Maple (light) & Deep Espresso Walnut (dark) 8x8 squares (dark corner at bottom-left)
        c.save();
        Path clip = new Path(); clip.addRoundRect(play, innerRad, innerRad, Path.Direction.CW); c.clipPath(clip);
        Path grain = new Path();
        for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++) {
            float sx = inL + col * sq, sy = inT + r * sq; boolean light = (r + col) % 2 == 0;
            Random sqRng = new Random(r * 41L + col * 103L + 777L); int shift = sqRng.nextInt(9) - 4;
            int c1 = shiftRgb(light ? 0xFFF6E7C8 : 0xFF452416, shift), c2 = shiftRgb(light ? 0xFFE2C69C : 0xFF2B140C, shift);
            p.setShader(new LinearGradient(sx, sy, sx + sq, sy + sq, c1, c2, Shader.TileMode.CLAMP));
            c.drawRect(sx, sy, sx + sq, sy + sq, p); p.setShader(null);

            c.save(); c.clipRect(sx, sy, sx + sq, sy + sq);
            s.setColor(light ? 0x1D966834 : 0x2A140703); s.setStrokeWidth(Math.max(0.9f, sq * 0.020f));
            boolean hGrain = ((r + col) % 2 == 0);
            for (int g = 0; g < 6; g++) {
                grain.reset(); float f = (g + 0.3f + sqRng.nextFloat() * 0.4f) / 6f, wv = (sqRng.nextFloat() - 0.5f) * sq * 0.13f;
                if (hGrain) { float gy = sy + sq * f; grain.moveTo(sx - 2, gy); grain.quadTo(sx + sq * 0.5f, gy + wv, sx + sq + 2, gy - wv * 0.45f); }
                else { float gx = sx + sq * f; grain.moveTo(gx, sy - 2); grain.quadTo(gx + wv, sy + sq * 0.5f, gx - wv * 0.45f, sy + sq + 2); }
                c.drawPath(grain, s);
            }
            s.setColor(light ? 0x26FFFFFF : 0x18D6A270); s.setStrokeWidth(Math.max(0.8f, sq * 0.013f));
            c.drawLine(sx + 0.6f, sy + 0.6f, sx + sq - 0.6f, sy + 0.6f, s); c.drawLine(sx + 0.6f, sy + 0.6f, sx + 0.6f, sy + sq - 0.6f, s);
            s.setColor(0x661C0A05); c.drawRect(sx, sy, sx + sq, sy + sq, s);
            c.restore();
        }

        // Studio sunlight bloom from upper-left + soft inner bezel recess shadow
        float sh = sq * 0.28f;
        p.setShader(new LinearGradient(inL, inT, inL, inT + sh, 0x4E000000, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT, inL + inSz, inT + sh, p);
        p.setShader(new LinearGradient(inL, inT, inL + sh, inT, 0x3E000000, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT, inL + sh, inT + inSz, p);
        p.setShader(new RadialGradient(inL + inSz * 0.15f, inT + inSz * 0.14f, inSz * 1.15f,
                new int[]{0x30FFF7E0, 0x10FFEBD0, 0x00000000, 0x2E0A0401}, new float[]{0f, 0.34f, 0.66f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(inL, inT, inL + inSz, inT + inSz, p); p.setShader(null);
        c.restore();

        s.setColor(0xFF1A0906); s.setStrokeWidth(Math.max(1.8f, sz * 0.0044f)); c.drawRoundRect(play, innerRad, innerRad, s);

        // Engraved brushed-brass board coordinates along border rails
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize(Math.max(8.5f, frame * 0.41f));
        for (int i = 0; i < 8; i++) {
            String file = String.valueOf((char) ('A' + i)), rank = String.valueOf(8 - i);
            float fx = inL + i * sq + sq * 0.5f, fy = sz - frame * 0.28f, rx = frame * 0.45f, ry = inT + i * sq + sq * 0.58f;
            tp.setColor(0xAA140603); c.drawText(file, fx + 0.8f, fy + 0.8f, tp); c.drawText(rank, rx + 0.8f, ry + 0.8f, tp);
            tp.setColor(0xFFF0D098); c.drawText(file, fx, fy, tp); c.drawText(rank, rx, ry, tp);
        }
    }

    private static void drawWoodRail(Canvas c, Paint p, Paint s, float[] pts, Shader grad, boolean horiz, float sz, float frame) {
        Path rail = new Path(); rail.moveTo(pts[0], pts[1]); rail.lineTo(pts[2], pts[3]); rail.lineTo(pts[4], pts[5]); rail.lineTo(pts[6], pts[7]); rail.close();
        p.setShader(grad); c.drawPath(rail, p); p.setShader(null);
        c.save(); c.clipPath(rail);
        s.setColor(0x261A0704); s.setStrokeWidth(Math.max(1f, sz * 0.0022f));
        for (int i = 0; i < 10; i++) {
            float off = (i + 0.4f) * (frame / 10f);
            if (horiz) { float y = (pts[1] == 0 ? 0 : sz - frame) + off; c.drawLine(0, y, sz, y, s); }
            else { float x = (pts[0] == 0 ? 0 : sz - frame) + off; c.drawLine(x, 0, x, sz, s); }
        }
        c.restore();
    }

    // ==================== HYPER-REALISTIC 3D LATHE-TURNED & STACKED CHECKER CACHES ====================

    private void rebuildPieceCaches(int sqPx) {
        cachedPiecePx = sqPx; int bmpSz = Math.max(52, Math.round(sqPx * 1.18f));
        for (int i = 0; i < 4; i++) {
            if (pieceCache[i] != null && !pieceCache[i].isRecycled()) pieceCache[i].recycle();
            Bitmap bmp = Bitmap.createBitmap(bmpSz, bmpSz, Bitmap.Config.ARGB_8888);
            drawRealisticChecker(new Canvas(bmp), (i == 0 || i == 2), (i == 2 || i == 3), bmpSz * 0.5f, bmpSz * 0.52f, bmpSz * 0.365f);
            pieceCache[i] = bmp;
        }
    }

    /** Renders a beveled, ribbed 3D hardwood checker (Dark Ebony vs Light Boxwood-Ivory); Kings are physically double-stacked + gold-crowned. */
    private static void drawRealisticChecker(Canvas c, boolean isDark, boolean isKing, float cx, float cy, float r) {
        if (isKing) {
            // Lower stacked disc (official PDF rule: King is crowned by stacking a captured man of the same color on top)
            drawSingleCheckerDisc(c, isDark, cx, cy + r * 0.10f, r, false);
            Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG); sh.setColor(0x66000000);
            c.drawCircle(cx, cy - r * 0.02f, r * 0.99f, sh); // Crisp shadow seam between stacked discs
            drawSingleCheckerDisc(c, isDark, cx, cy - r * 0.14f, r, true);
        } else {
            drawSingleCheckerDisc(c, isDark, cx, cy, r, false);
        }
    }

    private static void drawSingleCheckerDisc(Canvas c, boolean isDark, float cx, float cy, float r, boolean drawCrown) {
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND); s.setStrokeJoin(Paint.Join.ROUND);

        // 3D cylindrical wooden side-skirt + crisp outer edge visibility on dark walnut squares
        float thick = r * 0.14f;
        f.setColor(isDark ? 0xFF0A0B0F : 0xFFA4804E); c.drawCircle(cx, cy + thick, r * 0.99f, f);
        if (isDark) {
            s.setColor(0xAA6A7388); s.setStrokeWidth(Math.max(1f, r * 0.055f));
            c.drawArc(new RectF(cx - r * 0.98f, cy + thick - r * 0.98f, cx + r * 0.98f, cy + thick + r * 0.98f), 16f, 148f, false, s);
        }

        if (isDark) { // POLISHED EBONY-CHARCOAL DARK CHECKER
            f.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.34f, r * 1.50f,
                    new int[]{0xFF666F84, 0xFF2E333E, 0xFF161920, 0xFF090A0E}, new float[]{0f, 0.36f, 0.74f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f); f.setShader(null);
            drawWoodGrainClip(c, cx, cy, r, 0x209CA8C2);
            drawTurnedRing(c, s, cx, cy, r * 0.80f, r * 0.075f, 0xCC06070A, 0x99B4C0D8);
            drawTurnedRing(c, s, cx, cy, r * 0.56f, r * 0.068f, 0xBB06070A, 0x88A6B2CA);
            drawTurnedRing(c, s, cx, cy, r * 0.32f, r * 0.052f, 0xAA06070A, 0x6694A0B8);
            // Crisp warm-silver chamfer rim so dark pieces pop effortlessly on dark wood squares
            s.setColor(0x99C4CEE4); s.setStrokeWidth(Math.max(1.0f, r * 0.055f)); c.drawCircle(cx, cy, r * 0.96f, s);
            s.setColor(0xFF07080C); s.setStrokeWidth(Math.max(1.0f, r * 0.048f)); c.drawCircle(cx, cy, r * 0.99f, s);
        } else { // POLISHED WARM CREAM BOXWOOD-IVORY LIGHT CHECKER
            f.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.34f, r * 1.50f,
                    new int[]{0xFFFFFEFA, 0xFFF8E9C8, 0xFFE3C590, 0xFFBC965D}, new float[]{0f, 0.38f, 0.76f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f); f.setShader(null);
            drawWoodGrainClip(c, cx, cy, r, 0x1E8F6430);
            drawTurnedRing(c, s, cx, cy, r * 0.80f, r * 0.075f, 0x998C6735, 0xDDFFFFFF);
            drawTurnedRing(c, s, cx, cy, r * 0.56f, r * 0.068f, 0x888C6735, 0xBBFFFFFF);
            drawTurnedRing(c, s, cx, cy, r * 0.32f, r * 0.052f, 0x778C6735, 0x99FFFFFF);
            s.setColor(0xFF7B592D); s.setStrokeWidth(Math.max(1.1f, r * 0.062f)); c.drawCircle(cx, cy, r * 0.97f, s);
        }

        // Studio specular chamfer arc along upper-left rim
        s.setColor(isDark ? 0x88E2ECFF : 0xCCFFFFFF); s.setStrokeWidth(Math.max(0.9f, r * 0.052f));
        c.drawArc(new RectF(cx - r * 0.88f, cy - r * 0.88f, cx + r * 0.88f, cy + r * 0.88f), 196f, 72f, false, s);

        if (drawCrown) { // Brushed-gold inlaid royal crown medallion on top of the stacked King
            Path crown = new Path(); float cw = r * 0.46f, ch = r * 0.34f;
            crown.moveTo(cx - cw * 0.78f, cy + ch * 0.62f); crown.lineTo(cx - cw, cy - ch * 0.45f); crown.lineTo(cx - cw * 0.38f, cy + ch * 0.06f);
            crown.lineTo(cx, cy - ch * 0.74f); crown.lineTo(cx + cw * 0.38f, cy + ch * 0.06f); crown.lineTo(cx + cw, cy - ch * 0.45f);
            crown.lineTo(cx + cw * 0.78f, cy + ch * 0.62f); crown.close();
            f.setShader(new LinearGradient(cx - cw, cy - ch, cx + cw, cy + ch,
                    new int[]{0xFFFFF4B8, 0xFFF5C43E, 0xFFB88016}, new float[]{0f, 0.50f, 1f}, Shader.TileMode.CLAMP));
            c.drawPath(crown, f); f.setShader(null);
            s.setColor(0xBB634006); s.setStrokeWidth(Math.max(0.9f, r * 0.046f)); c.drawPath(crown, s);
            f.setColor(0xFFFFE585); c.drawRoundRect(new RectF(cx - cw * 0.78f, cy + ch * 0.70f, cx + cw * 0.78f, cy + ch * 0.93f), r * 0.06f, r * 0.06f, f);
        }
    }

    private static void drawWoodGrainClip(Canvas c, float cx, float cy, float r, int col) {
        c.save(); Path clip = new Path(); clip.addCircle(cx, cy, r * 0.94f, Path.Direction.CW); c.clipPath(clip);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG); g.setStyle(Paint.Style.STROKE); g.setColor(col); g.setStrokeWidth(Math.max(0.8f, r * 0.044f));
        Path p = new Path();
        for (int i = -2; i <= 2; i++) {
            float y = cy + i * r * 0.32f; p.reset(); p.moveTo(cx - r, y - r * 0.12f); p.quadTo(cx, y + r * 0.18f, cx + r, y - r * 0.08f); c.drawPath(p, g);
        }
        c.restore();
    }

    private static void drawTurnedRing(Canvas c, Paint s, float cx, float cy, float gr, float sw, int darkCol, int hiCol) {
        s.setColor(darkCol); s.setStrokeWidth(Math.max(0.95f, sw)); c.drawCircle(cx, cy, gr, s);
        s.setColor(hiCol); s.setStrokeWidth(Math.max(0.75f, sw * 0.55f));
        c.drawArc(new RectF(cx - gr, cy - gr, cx + gr, cy + gr), 15f, 110f, false, s);
    }

    // ==================== MAIN GAME RENDERING ====================

    public void draw(Canvas c) {
        if (boardRect.width() <= 1f || boardRect.height() <= 1f) return;

        paint.setColor(themeMode == 0 ? 0x3A000000 : 0x5E000000);
        tmpRect.set(boardRect.left + 4f * dp, boardRect.top + 8f * dp, boardRect.right + 5f * dp, boardRect.bottom + 11f * dp);
        c.drawRoundRect(tmpRect, boardRect.width() * 0.038f, boardRect.width() * 0.038f, paint);

        Bitmap bc = boardCache;
        if (bc != null && !bc.isRecycled()) { srcRect.set(0, 0, bc.getWidth(), bc.getHeight()); c.drawBitmap(bc, srcRect, boardRect, bmpPaint); }

        float frame = boardRect.width() * FRAME_FRAC, inL = boardRect.left + frame, inT = boardRect.top + frame;
        float inSz = boardRect.width() - frame * 2f, sq = inSz / 8f; if (sq <= 0f) return;

        // 1. Last move clean golden border highlight
        if (inBounds(lastFR, lastFC)) {
            drawSquareOutline(c, inL + lastFC * sq, inT + lastFR * sq, sq, 0x2AFACC15, 0x99FDE047, 1.8f * dp);
            drawSquareOutline(c, inL + lastTC * sq, inT + lastTR * sq, sq, 0x2AFACC15, 0x99FDE047, 1.8f * dp);
        }

        // 2. Pulsing gold ring around pieces that have a mandatory jump
        boolean humanTurn = !gameOver && !computerThinking && (bottomTurn || !vsComputer);
        if (humanTurn && !legalMoves.isEmpty() && legalMoves.get(0).isCapture && selR < 0) {
            float pulse = 0.65f + 0.35f * (float) Math.sin(hintPulse);
            strokePaint.setColor(((int) (pulse * 210) << 24) | 0x00FACC15); strokePaint.setStrokeWidth(2.6f * dp);
            for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++)
                if (hasLegalMoveFrom(r, col)) c.drawCircle(inL + (col + 0.5f) * sq, inT + (r + 0.5f) * sq, sq * 0.44f, strokePaint);
        }

        // 3. Selected piece emerald highlight
        if (inBounds(selR, selC)) drawSquareOutline(c, inL + selC * sq, inT + selR * sq, sq, 0x4822C55E, 0xEE4ADE80, 2.4f * dp);

        // 4. Luminous green move dots & gold/crimson jump landing rings
        if (humanTurn) {
            float pulse = 0.88f + 0.12f * (float) Math.sin(hintPulse);
            for (int i = 0; i < selectedMoves.size(); i++) {
                Move m = selectedMoves.get(i); float mx = inL + (m.tc + 0.5f) * sq, my = inT + (m.tr + 0.5f) * sq;
                if (m.isCapture) {
                    paint.setColor(0x4AEF473A); c.drawCircle(mx, my, sq * 0.28f * pulse, paint);
                    strokePaint.setColor(0xEEFACC15); strokePaint.setStrokeWidth(2.6f * dp); c.drawCircle(mx, my, sq * 0.31f * pulse, strokePaint);
                } else {
                    paint.setColor(0x55F5E8C8); c.drawCircle(mx, my, sq * 0.23f * pulse, paint);
                    paint.setColor(0xEE18C935); c.drawCircle(mx, my, sq * 0.175f * pulse, paint);
                }
            }
        }

        // 5. Stationary 3D Checker pieces
        for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++) {
            int p = board[r][col]; if (p == 0 || (animProgress < 1f && r == animTR && col == animTC)) continue;
            drawPieceOnSquare(c, p, inL + (col + 0.5f) * sq, inT + (r + 0.5f) * sq, sq, 0f);
        }

        // 6. Smooth lifted glide / jump-arc animation
        if (animProgress < 1f && animPiece != 0) {
            float ease = 1f - (1f - animProgress) * (1f - animProgress) * (1f - animProgress);
            float lift = (float) Math.sin(animProgress * Math.PI) * (animWasCapture ? 1.50f : 0.82f);
            float ax = inL + (animFC + (animTC - animFC) * ease + 0.5f) * sq, ay = inT + (animFR + (animTR - animFR) * ease + 0.5f) * sq;
            drawPieceOnSquare(c, animPiece, ax, ay, sq, lift);
        }

        // 7. Scoreboard Pill & Floating Rules Notification Toast
        drawScoreboardPill(c);
        if (toastTimer > 0f && !toastText.isEmpty()) {
            textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(12.2f * dp);
            float tw = Math.min(boardRect.width() - 24f * dp, textPaint.measureText(toastText) + 28f * dp);
            tmpRect.set(boardRect.centerX() - tw * 0.5f, boardRect.top + 12f * dp, boardRect.centerX() + tw * 0.5f, boardRect.top + 40f * dp);
            paint.setColor(colToastBg); c.drawRoundRect(tmpRect, 14f * dp, 14f * dp, paint);
            textPaint.setColor(colToastText); c.drawText(toastText, tmpRect.centerX(), tmpRect.centerY() + 4.5f * dp, textPaint);
        }
    }

    private void drawSquareOutline(Canvas c, float sx, float sy, float sq, int fillCol, int borderCol, float bw) {
        paint.setColor(fillCol); tmpRect.set(sx + 1.5f * dp, sy + 1.5f * dp, sx + sq - 1.5f * dp, sy + sq - 1.5f * dp);
        c.drawRoundRect(tmpRect, 4f * dp, 4f * dp, paint);
        strokePaint.setColor(borderCol); strokePaint.setStrokeWidth(bw); c.drawRoundRect(tmpRect, 4f * dp, 4f * dp, strokePaint);
    }

    private boolean hasLegalMoveFrom(int r, int c) {
        for (int i = 0; i < legalMoves.size(); i++) { Move m = legalMoves.get(i); if (m.fr == r && m.fc == c) return true; }
        return false;
    }

    private void drawPieceOnSquare(Canvas c, int code, float cx, float cy, float sq, float lift) {
        float shOffX = sq * (0.06f + lift * 0.09f), shOffY = sq * (0.10f + lift * 0.12f);
        paint.setColor(lift > 0.02f ? 0x38000000 : 0x5E000000);
        tmpRect.set(cx - sq * 0.41f + shOffX, cy - sq * 0.36f + shOffY, cx + sq * 0.41f + shOffX, cy + sq * 0.44f + shOffY);
        c.drawOval(tmpRect, paint);

        boolean isDark = (code > 0) == bottomIsDark, isKing = Math.abs(code) == 2;
        Bitmap bmp = pieceCache[(isDark ? 0 : 1) + (isKing ? 2 : 0)];
        if (bmp != null && !bmp.isRecycled()) {
            float half = sq * (0.55f + lift * 0.07f), liftY = lift * sq * 0.18f;
            tmpRect.set(cx - half, cy - half - liftY, cx + half, cy + half - liftY);
            srcRect.set(0, 0, bmp.getWidth(), bmp.getHeight()); c.drawBitmap(bmp, srcRect, tmpRect, bmpPaint);
        }
    }

    private void drawScoreboardPill(Canvas c) {
        if (scoreRect.width() <= 1f || scoreRect.height() <= 1f) return;
        float rad = scoreRect.height() * 0.5f;
        paint.setColor(colCard); c.drawRoundRect(scoreRect, rad, rad, paint);
        strokePaint.setColor(colCardBorder); strokePaint.setStrokeWidth(1.4f * dp); c.drawRoundRect(scoreRect, rad, rad, strokePaint);

        float pad = 5f * dp, halfW = (scoreRect.width() - pad * 3f) * 0.5f;
        RectF leftBox = new RectF(scoreRect.left + pad, scoreRect.top + pad, scoreRect.left + pad + halfW, scoreRect.bottom - pad);
        RectF rightBox = new RectF(leftBox.right + pad, scoreRect.top + pad, scoreRect.right - pad, scoreRect.bottom - pad);
        float subRad = leftBox.height() * 0.5f;

        if (!gameOver) {
            RectF active = bottomTurn ? leftBox : rightBox;
            paint.setColor(themeMode == 0 ? colPillTile : colDarkPill); c.drawRoundRect(active, subRad, subRad, paint);
            strokePaint.setColor(bottomTurn ? 0x9924C965 : 0x994B89F5); strokePaint.setStrokeWidth(1.5f * dp);
            c.drawRoundRect(active, subRad, subRad, strokePaint);
        }

        float discR = Math.min(11.5f * dp, leftBox.height() * 0.32f);
        String bLabel = bottomIsDark ? "Dark" : "Light", tLabel = vsComputer ? "Comp" : (bottomIsDark ? "Light" : "Dark");

        drawRealisticChecker(c, bottomIsDark, false, leftBox.left + discR + 10f * dp, leftBox.centerY(), discR);
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(13f * dp); textPaint.setColor(bottomTurn ? colTextPrimary : colTextSecondary);
        c.drawText(bLabel, leftBox.left + discR * 2f + 16f * dp, leftBox.centerY() + 4.5f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT); textPaint.setTextSize(16f * dp); textPaint.setColor(colTextPrimary);
        c.drawText(String.valueOf(bottomCount), leftBox.right - 12f * dp, leftBox.centerY() + 5.5f * dp, textPaint);

        drawRealisticChecker(c, !bottomIsDark, false, rightBox.right - discR - 10f * dp, rightBox.centerY(), discR);
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(16f * dp); textPaint.setColor(colTextPrimary);
        c.drawText(String.valueOf(topCount), rightBox.left + 12f * dp, rightBox.centerY() + 5.5f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT); textPaint.setTextSize(13f * dp); textPaint.setColor(!bottomTurn ? colTextPrimary : colTextSecondary);
        c.drawText(tLabel, rightBox.right - discR * 2f - 16f * dp, rightBox.centerY() + 4.5f * dp, textPaint);
    }

    /** Renders a realistic miniature sunlit hardwood Checkers board with 3D Dark/Light pieces & stacked King for the Hub card. */
    public static void drawMiniPreview(Canvas c, RectF r, float dp) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG); s.setStyle(Paint.Style.STROKE);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, new int[]{0xFF944A32, 0xFF5A2316, 0xFF220A06}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 14f * dp, 14f * dp, p); p.setShader(null);

        float ins = r.width() * 0.09f; RectF play = new RectF(r.left + ins, r.top + ins, r.right - ins, r.bottom - ins);
        c.save(); Path clip = new Path(); clip.addRoundRect(play, 8f * dp, 8f * dp, Path.Direction.CW); c.clipPath(clip);
        float sq = play.width() / 4f;
        for (int row = 0; row < 4; row++) for (int col = 0; col < 4; col++) {
            float sx = play.left + col * sq, sy = play.top + row * sq; boolean light = (row + col) % 2 == 0;
            p.setShader(new LinearGradient(sx, sy, sx + sq, sy + sq, light ? 0xFFF6E7C8 : 0xFF452416, light ? 0xFFE2C69C : 0xFF2B140C, Shader.TileMode.CLAMP));
            c.drawRect(sx, sy, sx + sq, sy + sq, p);
        }
        p.setShader(null);

        float dr = sq * 0.34f; int[][] items = {{0,1,0,0},{1,2,0,0},{2,1,1,1},{3,2,1,0}};
        for (int[] it : items) {
            float dx = play.left + (it[1] + 0.5f) * sq, dy = play.top + (it[0] + 0.5f) * sq;
            p.setColor(0x52000000); c.drawCircle(dx + 1.3f * dp, dy + 1.8f * dp, dr, p);
            drawRealisticChecker(c, it[2] == 1, it[3] == 1, dx, dy, dr);
        }
        c.restore();
        s.setColor(0xCCF3E2C2); s.setStrokeWidth(1.1f * dp);
        c.drawRoundRect(new RectF(play.left - 1f * dp, play.top - 1f * dp, play.right + 1f * dp, play.bottom + 1f * dp), 9f * dp, 9f * dp, s);
    }
}