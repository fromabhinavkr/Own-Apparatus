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
import java.util.List;
import java.util.Random;

/** Standalone Realistic Othello Engine & Renderer with Mitered Walnut-and-Felt Board, 3D Dual-Faced Discs & Full Official Rules. */
@SuppressWarnings("SpellCheckingInspection")
public class OthelloGameEngine {

    public interface Callback {
        void onPlayWoodMove(); void onPlayFlip(); void onPlayWin();
        void onVibrate(int ms); void onSpawnParticles(float x, float y, int color);
        void onGameOver(String title, String scoreText, boolean victory); void onRequestInvalidate();
    }

    private static final float FRAME_FRAC = 0.064f;
    private static final int[][] DIRS = {{-1,-1},{-1,0},{-1,1},{0,-1},{0,1},{1,-1},{1,0},{1,1}};
    private static final int[][] POS_WEIGHTS = {
            {120,-24,20,6,6,20,-24,120}, {-24,-44,-6,-4,-4,-6,-44,-24}, {20,-6,14,4,4,14,-6,20}, {6,-4,4,2,2,4,-4,6},
            {6,-4,4,2,2,4,-4,6}, {20,-6,14,4,4,14,-6,20}, {-24,-44,-6,-4,-4,-6,-44,-24}, {120,-24,20,6,6,20,-24,120}
    };

    private final float dp; private final Callback callback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int themeMode = 1, colCard = 0xFF242730, colCardBorder = 0xFF333846, colTextPrimary = Color.WHITE;
    private int colTextSecondary = 0xFFA0A9BC, colDarkPill = 0xFF171A22, colPillTile = 0xFFDCE4FF;
    private int colToastBg = 0xDD1E232E, colToastText = 0xFFDCE4FF;

    private final RectF boardRect = new RectF(), scoreRect = new RectF(), tmpRect = new RectF(); private final Rect srcRect = new Rect();
    private Bitmap boardCache; private int cachedBoardPx = -1, cachedDiscPx = -1;
    private final Bitmap[] discCache = new Bitmap[2]; // 0=Black Onyx, 1=Warm Ivory

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG), textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    // Core Othello State: 0=empty, 1=Black (always first), 2=White (Player 2 / Computer)
    private final int[][] board = new int[8][8]; private final boolean[][] legalGrid = new boolean[8][8];
    private final float[][] flipAnim = new float[8][8], flipDelay = new float[8][8], placeAnim = new float[8][8];
    private final int[][] flipFrom = new int[8][8];

    private boolean vsComputer = true, blackTurn = true, computerThinking, gameOver;
    private int blackCount = 2, whiteCount = 2, blackReserve = 30, whiteReserve = 30, lastR = -1, lastC = -1;
    private float hintPulse, toastTimer; private String toastText = ""; private volatile int sessionId;

    public OthelloGameEngine(float dp, Callback callback) {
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

    public void setVsComputer(boolean vsComputer) { this.vsComputer = vsComputer; }

    public void setLayout(RectF board, RectF score) {
        if (board == null || score == null || board.width() <= 1f || board.height() <= 1f) return;
        boardRect.set(board); scoreRect.set(score);
        int bPx = Math.max(128, Math.round(boardRect.width()));
        if (Math.abs(bPx - cachedBoardPx) > 4) rebuildBoardCache(bPx);
        int dPx = Math.max(44, Math.round((boardRect.width() * (1f - FRAME_FRAC * 2f)) / 8f));
        if (Math.abs(dPx - cachedDiscPx) > 3) rebuildDiscCaches(dPx);
    }

    public void start() {
        sessionId++; mainHandler.removeCallbacksAndMessages(null);
        gameOver = false; blackTurn = true; computerThinking = false; lastR = -1; lastC = -1;
        blackReserve = 30; whiteReserve = 30; toastText = ""; toastTimer = 0f; // 32 discs each - 2 placed at center
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            board[r][c] = 0; legalGrid[r][c] = false; flipAnim[r][c] = 1f; flipDelay[r][c] = 0f; flipFrom[r][c] = 0; placeAnim[r][c] = 1f;
        }
        // Official Figure 1 starting setup: White at (3,3),(4,4); Black at (3,4),(4,3)
        board[3][3] = 2; board[4][4] = 2; board[3][4] = 1; board[4][3] = 1;
        recountAndRefreshMoves(); callback.onRequestInvalidate();
    }

    public void cancelPending() { sessionId++; computerThinking = false; mainHandler.removeCallbacksAndMessages(null); }

    public void release() {
        cancelPending();
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        boardCache = null; cachedBoardPx = -1;
        for (int i = 0; i < discCache.length; i++) {
            if (discCache[i] != null && !discCache[i].isRecycled()) discCache[i].recycle();
            discCache[i] = null;
        }
        cachedDiscPx = -1;
    }

    public String getHudStatusText() {
        if (computerThinking) return "Computer Thinking...";
        String turn = blackTurn ? "Black's Turn" : (vsComputer ? "Computer's Turn" : "White's Turn");
        return turn + "  •  " + blackCount + ":" + whiteCount;
    }

    // ==================== INPUT & OFFICIAL RULES EXECUTION ====================

    public void handleTouch(float x, float y) {
        if (gameOver || computerThinking) return;
        float frame = boardRect.width() * FRAME_FRAC, inL = boardRect.left + frame, inT = boardRect.top + frame;
        float inSz = boardRect.width() - frame * 2f, sq = inSz / 8f;
        if (sq <= 0f || x < inL || x >= inL + inSz || y < inT || y >= inT + inSz) return;
        int col = (int) ((x - inL) / sq), row = (int) ((y - inT) / sq);
        // Rule 2 & 8: Only place on empty legal square that outflanks >= 1 opponent disc; placed discs never move
        if (row >= 0 && row < 8 && col >= 0 && col < 8 && board[row][col] == 0 && legalGrid[row][col]) executeMove(row, col);
    }

    private void executeMove(int row, int col) {
        int player = blackTurn ? 1 : 2;
        List<int[]> flips = collectFlips(board, row, col, player); // Rules 3, 4, 5, 6: all direct-line outflanks only, no skipping own disc
        if (flips.isEmpty()) return;

        // Rule 9: Each player starts with 32 discs (30 reserve); if out of discs with a legal move, opponent supplies a disc
        boolean borrowedDisc = false;
        if (player == 1) { if (blackReserve > 0) blackReserve--; else if (whiteReserve > 0) { whiteReserve--; borrowedDisc = true; } }
        else { if (whiteReserve > 0) whiteReserve--; else if (blackReserve > 0) { blackReserve--; borrowedDisc = true; } }

        board[row][col] = player; placeAnim[row][col] = 0.01f; flipAnim[row][col] = 1f; flipDelay[row][col] = 0f;
        lastR = row; lastC = col;

        for (int i = 0; i < flips.size(); i++) {
            int fr = flips.get(i)[0], fc = flips.get(i)[1];
            flipFrom[fr][fc] = board[fr][fc]; board[fr][fc] = player; flipAnim[fr][fc] = 0f;
            flipDelay[fr][fc] = Math.min(0.24f, (Math.max(Math.abs(fr - row), Math.abs(fc - col)) - 1) * 0.055f);
        }

        callback.onPlayWoodMove(); if (flips.size() >= 3) callback.onPlayFlip(); callback.onVibrate(flips.size() >= 4 ? 24 : 15);

        if ((row == 0 || row == 7) && (col == 0 || col == 7)) {
            float frame = boardRect.width() * FRAME_FRAC, sq = (boardRect.width() - frame * 2f) / 8f;
            callback.onSpawnParticles(boardRect.left + frame + (col + 0.5f) * sq, boardRect.top + frame + (row + 0.5f) * sq,
                    player == 1 ? 0xFF94A3B8 : 0xFFFDF8EC);
        }

        if (borrowedDisc) {
            toastText = (player == 1 ? "Black" : (vsComputer ? "Computer" : "White")) + " borrowed a disc from opponent";
            toastTimer = 2.1f;
        }

        // Rule 2 & Ending the Game: switch turns, auto-pass if no legal move, end immediately if neither player can move (even < 64 discs)
        blackTurn = !blackTurn; recountAndRefreshMoves();
        int curMoves = countLegalMoves(legalGrid);
        if (curMoves == 0) {
            blackTurn = !blackTurn; recountAndRefreshMoves();
            if (countLegalMoves(legalGrid) == 0 || blackCount + whiteCount >= 64) { finishGame(); return; }
            String skipped = blackTurn ? (vsComputer ? "Computer" : "White") : "Black";
            toastText = skipped + " has no legal move — Pass!"; toastTimer = 2.3f;
        } else if (blackCount + whiteCount >= 64) { finishGame(); return; }

        if (vsComputer && !blackTurn && !gameOver) {
            computerThinking = true; final int runId = sessionId;
            mainHandler.postDelayed(() -> runComputerAsync(runId), 400);
        }
        callback.onRequestInvalidate();
    }

    private void finishGame() {
        gameOver = true; computerThinking = false;
        int margin = Math.abs(blackCount - whiteCount); // Official Scoring: difference between larger and smaller disc count
        String title = blackCount > whiteCount ? "Black Wins!" : (whiteCount > blackCount ? (vsComputer ? "Computer Wins!" : "White Wins!") : "Draw!");
        boolean victory = blackCount > whiteCount || (whiteCount > blackCount && !vsComputer);
        String score = "Black: " + blackCount + "  •  White: " + whiteCount + (margin > 0 ? ("  (+" + margin + ")") : "");
        callback.onPlayWin(); callback.onGameOver(title, score, victory);
    }

    private void recountAndRefreshMoves() {
        blackCount = 0; whiteCount = 0; int player = blackTurn ? 1 : 2;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            if (board[r][c] == 1) blackCount++; else if (board[r][c] == 2) whiteCount++;
            legalGrid[r][c] = (board[r][c] == 0) && hasAnyFlip(board, r, c, player);
        }
    }

    public void update(float dt) {
        dt = Math.max(0f, Math.min(dt, 0.05f)); hintPulse += dt * 3.4f;
        if (toastTimer > 0f) toastTimer = Math.max(0f, toastTimer - dt);
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            if (placeAnim[r][c] < 1f) placeAnim[r][c] = Math.min(1f, placeAnim[r][c] + dt * 6.5f);
            if (flipAnim[r][c] < 1f) {
                if (flipDelay[r][c] > 0f) flipDelay[r][c] = Math.max(0f, flipDelay[r][c] - dt);
                else flipAnim[r][c] = Math.min(1f, flipAnim[r][c] + dt * 4.2f);
            }
        }
    }

    // ==================== OTHELLO RULES & ALPHA-BETA COMPUTER AI ====================

    private void runComputerAsync(final int runId) {
        if (runId != sessionId || gameOver || blackTurn) { computerThinking = false; return; }
        final int[][] snap = copyBoard(board);
        new Thread(() -> {
            int[] best = findBestComputerMove(snap);
            mainHandler.post(() -> {
                computerThinking = false;
                if (runId == sessionId && !gameOver && !blackTurn && best != null) executeMove(best[0], best[1]);
            });
        }, "OthelloComputerAI").start();
    }

    private static int[] findBestComputerMove(int[][] b) {
        List<int[]> moves = getLegalMovesList(b, 2);
        if (moves.isEmpty()) return null; if (moves.size() == 1) return moves.get(0);
        int depth = countEmpty(b) <= 10 ? 5 : 4;
        moves.sort((a, c) -> Integer.compare(POS_WEIGHTS[c[0]][c[1]], POS_WEIGHTS[a[0]][a[1]]));
        Random r = new Random(); int[] best = moves.get(0); int bestVal = Integer.MIN_VALUE, alpha = -1_000_000, beta = 1_000_000;
        for (int[] mv : moves) {
            int[][] nx = copyBoard(b); applyMoveOnCopy(nx, mv[0], mv[1], 2);
            int val = minimax(nx, depth - 1, alpha, beta, 1) + r.nextInt(5) - 2;
            if (val > bestVal) { bestVal = val; best = mv; }
            alpha = Math.max(alpha, bestVal);
        }
        return best;
    }

    private static int minimax(int[][] b, int depth, int alpha, int beta, int player) {
        if (depth == 0) return evaluateBoard(b);
        List<int[]> moves = getLegalMovesList(b, player);
        if (moves.isEmpty()) {
            int other = 3 - player;
            return getLegalMovesList(b, other).isEmpty() ? evaluateTerminal(b) : minimax(b, depth - 1, alpha, beta, other);
        }
        moves.sort((a, c) -> Integer.compare(POS_WEIGHTS[c[0]][c[1]], POS_WEIGHTS[a[0]][a[1]]));
        boolean max = (player == 2); int best = max ? -1_000_000 : 1_000_000;
        for (int[] mv : moves) {
            int[][] nx = copyBoard(b); applyMoveOnCopy(nx, mv[0], mv[1], player);
            int ev = minimax(nx, depth - 1, alpha, beta, 3 - player);
            if (max) { if (ev > best) best = ev; if (ev > alpha) alpha = ev; } else { if (ev < best) best = ev; if (ev < beta) beta = ev; }
            if (beta <= alpha) break;
        }
        return best;
    }

    private static int evaluateTerminal(int[][] b) {
        int diff = 0; for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) diff += b[r][c] == 2 ? 1 : (b[r][c] == 1 ? -1 : 0);
        return diff > 0 ? (50_000 + diff * 100) : (diff < 0 ? (-50_000 + diff * 100) : 0);
    }

    private static int evaluateBoard(int[][] b) {
        int empty = 0, posScore = 0, discDiff = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int v = b[r][c]; if (v == 0) { empty++; continue; }
            int w = POS_WEIGHTS[r][c]; if (v == 2) { posScore += w; discDiff++; } else { posScore -= w; discDiff--; }
        }
        if (empty == 0) return evaluateTerminal(b);
        posScore += adjustCornerBonus(b, 0, 0, 1, 1) + adjustCornerBonus(b, 0, 7, 1, 6) + adjustCornerBonus(b, 7, 0, 6, 1) + adjustCornerBonus(b, 7, 7, 6, 6);
        int mob = getLegalMovesList(b, 2).size() - getLegalMovesList(b, 1).size();
        return empty <= 12 ? (discDiff * 24 + posScore + mob * 6) : (posScore + mob * 14 + discDiff * 2);
    }

    private static int adjustCornerBonus(int[][] b, int cr, int cc, int xr, int xc) {
        int corner = b[cr][cc]; return (corner == 0 || b[xr][xc] != corner) ? 0 : (corner == 2 ? 50 : -50);
    }

    private static boolean hasAnyFlip(int[][] b, int r, int c, int player) {
        int opp = 3 - player;
        for (int[] d : DIRS) {
            int nr = r + d[0], nc = c + d[1], count = 0;
            while (nr >= 0 && nr < 8 && nc >= 0 && nc < 8 && b[nr][nc] == opp) { nr += d[0]; nc += d[1]; count++; }
            if (count > 0 && nr >= 0 && nr < 8 && nc >= 0 && nc < 8 && b[nr][nc] == player) return true;
        }
        return false;
    }

    private static List<int[]> collectFlips(int[][] b, int r, int c, int player) {
        List<int[]> total = new ArrayList<>(); int opp = 3 - player;
        for (int[] d : DIRS) {
            int nr = r + d[0], nc = c + d[1]; List<int[]> line = new ArrayList<>();
            while (nr >= 0 && nr < 8 && nc >= 0 && nc < 8 && b[nr][nc] == opp) { line.add(new int[]{nr, nc}); nr += d[0]; nc += d[1]; }
            if (!line.isEmpty() && nr >= 0 && nr < 8 && nc >= 0 && nc < 8 && b[nr][nc] == player) total.addAll(line);
        }
        return total;
    }

    private static List<int[]> getLegalMovesList(int[][] b, int player) {
        List<int[]> list = new ArrayList<>();
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if (b[r][c] == 0 && hasAnyFlip(b, r, c, player)) list.add(new int[]{r, c});
        return list;
    }

    private static void applyMoveOnCopy(int[][] b, int r, int c, int player) {
        List<int[]> flips = collectFlips(b, r, c, player); b[r][c] = player; for (int[] f : flips) b[f[0]][f[1]] = player;
    }

    private static int countLegalMoves(boolean[][] g) { int n = 0; for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if (g[r][c]) n++; return n; }
    private static int countEmpty(int[][] b) { int n = 0; for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if (b[r][c] == 0) n++; return n; }
    private static int[][] copyBoard(int[][] src) { int[][] dst = new int[8][8]; for (int r = 0; r < 8; r++) System.arraycopy(src[r], 0, dst[r], 0, 8); return dst; }

    // ==================== REALISTIC MITERED WALNUT & EMERALD BAIZE FELT BOARD ====================

    private void rebuildBoardCache(int sizePx) {
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        cachedBoardPx = sizePx; boardCache = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(boardCache); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND);

        float sz = sizePx, outerRad = sz * 0.044f, frame = sz * FRAME_FRAC;
        float inL = frame, inT = frame, inSz = sz - frame * 2f, sq = inSz / 8f, innerRad = sz * 0.020f;
        RectF full = new RectF(0f, 0f, sz, sz), play = new RectF(inL, inT, inL + inSz, inT + inSz);

        // 1. Four 45-degree mitered dark walnut hardwood rails lit from upper-left studio lamp
        c.save();
        Path outerClip = new Path(); outerClip.addRoundRect(full, outerRad, outerRad, Path.Direction.CW); c.clipPath(outerClip);
        drawWoodRail(c, p, s, new float[]{0,0, sz,0, inL+inSz,inT, inL,inT},
                new LinearGradient(0, 0, sz, frame, new int[]{0xFF6B4830, 0xFF472C1B, 0xFF2F1B10}, null, Shader.TileMode.CLAMP), true, sz, frame);
        drawWoodRail(c, p, s, new float[]{0,0, inL,inT, inL,inT+inSz, 0,sz},
                new LinearGradient(0, 0, frame, sz, new int[]{0xFF62402A, 0xFF3E2617, 0xFF29170D}, null, Shader.TileMode.CLAMP), false, sz, frame);
        drawWoodRail(c, p, s, new float[]{sz,0, sz,sz, inL+inSz,inT+inSz, inL+inSz,inT},
                new LinearGradient(inL+inSz, 0, sz, sz, new int[]{0xFF3F2617, 0xFF25150C, 0xFF140B06}, null, Shader.TileMode.CLAMP), false, sz, frame);
        drawWoodRail(c, p, s, new float[]{0,sz, inL,inT+inSz, inL+inSz,inT+inSz, sz,sz},
                new LinearGradient(0, inT+inSz, sz, sz, new int[]{0xFF351F12, 0xFF1E1109, 0xFF100804}, null, Shader.TileMode.CLAMP), true, sz, frame);

        // Crisp 45-degree carpenter miter seams
        s.setColor(0x99120804); s.setStrokeWidth(Math.max(1.2f, sz * 0.0026f));
        c.drawLine(0, 0, inL, inT, s); c.drawLine(sz, 0, inL + inSz, inT, s);
        c.drawLine(0, sz, inL, inT + inSz, s); c.drawLine(sz, sz, inL + inSz, inT + inSz, s);
        c.restore();

        // Varnished outer bevel catchlight & inlaid brushed-brass inner molding
        s.setShader(new LinearGradient(0, 0, sz, sz, 0x77F0CFA8, 0x880B0603, Shader.TileMode.CLAMP));
        s.setStrokeWidth(Math.max(2f, sz * 0.0052f));
        c.drawRoundRect(new RectF(s.getStrokeWidth() * 0.5f, s.getStrokeWidth() * 0.5f, sz - s.getStrokeWidth() * 0.5f, sz - s.getStrokeWidth() * 0.5f), outerRad, outerRad, s);
        s.setShader(null);

        float trimOff = sz * 0.0055f;
        s.setColor(0xFF1A0D06); s.setStrokeWidth(Math.max(2.2f, sz * 0.0060f));
        c.drawRoundRect(new RectF(inL - trimOff, inT - trimOff, inL + inSz + trimOff, inT + inSz + trimOff), innerRad + trimOff, innerRad + trimOff, s);
        s.setColor(0xFFD5B16D); s.setStrokeWidth(Math.max(1.3f, sz * 0.0034f));
        c.drawRoundRect(new RectF(inL - trimOff * 0.45f, inT - trimOff * 0.45f, inL + inSz + trimOff * 0.45f, inT + inSz + trimOff * 0.45f), innerRad + trimOff * 0.45f, innerRad + trimOff * 0.45f, s);

        // 2. Lush Tournament Emerald Baize Felt Surface with upper-left studio light falloff
        p.setShader(new RadialGradient(inL + inSz * 0.28f, inT + inSz * 0.26f, inSz * 0.96f,
                new int[]{0xFF239159, 0xFF187646, 0xFF105732, 0xFF0A3D22}, new float[]{0f, 0.38f, 0.76f, 1f}, Shader.TileMode.CLAMP));
        c.drawRoundRect(play, innerRad, innerRad, p); p.setShader(null);

        c.save();
        Path playClip = new Path(); playClip.addRoundRect(play, innerRad, innerRad, Path.Direction.CW); c.clipPath(playClip);

        // Subtle checkerboard felt sheen + realistic woven baize fiber grain
        p.setColor(0x0BFFFFFF);
        for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++)
            if ((r + col) % 2 == 0) c.drawRect(inL + col * sq, inT + r * sq, inL + (col + 1) * sq, inT + (r + 1) * sq, p);

        Random frng = new Random(909L);
        for (int i = 0; i < 420; i++) {
            float fx = inL + frng.nextFloat() * inSz, fy = inT + frng.nextFloat() * inSz, len = Math.max(1.2f, sz * 0.0045f);
            s.setColor(i % 2 == 0 ? 0x0F000000 : 0x0BFFFFFF); s.setStrokeWidth(Math.max(0.7f, sz * 0.0014f));
            c.drawLine(fx, fy, fx + (frng.nextFloat() - 0.5f) * len, fy + (frng.nextFloat() - 0.5f) * len, s);
        }

        // Recessed tournament 8x8 carved grid lines + micro-bevel highlights
        s.setColor(0xCC062616); s.setStrokeWidth(Math.max(1.3f, sz * 0.0034f));
        for (int i = 1; i < 8; i++) { float gx = inL + i * sq, gy = inT + i * sq; c.drawLine(gx, inT, gx, inT + inSz, s); c.drawLine(inL, gy, inL + inSz, gy, s); }
        s.setColor(0x1BFFFFFF); s.setStrokeWidth(Math.max(0.8f, sz * 0.0018f));
        for (int i = 1; i < 8; i++) { float gx = inL + i * sq + 1.3f, gy = inT + i * sq + 1.3f; c.drawLine(gx, inT, gx, inT + inSz, s); c.drawLine(inL, gy, inL + inSz, gy, s); }

        // 4 Official Othello reference dots at intersections (2,2), (2,6), (6,2), (6,6)
        float dotR = Math.max(2.8f, sq * 0.082f); int[] idx = {2, 6};
        for (int r : idx) for (int col : idx) {
            float dx = inL + col * sq, dy = inT + r * sq;
            p.setColor(0x28FFFFFF); c.drawCircle(dx + 0.7f, dy + 0.7f, dotR * 1.05f, p);
            p.setColor(0xEE041D11); c.drawCircle(dx, dy, dotR, p);
        }

        // Deep recessed inner cushion shadows cast onto the green felt
        float sh = sq * 0.34f;
        p.setShader(new LinearGradient(inL, inT, inL, inT + sh, 0x5E000000, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT, inL + inSz, inT + sh, p);
        p.setShader(new LinearGradient(inL, inT, inL + sh, inT, 0x4E000000, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT, inL + sh, inT + inSz, p);
        p.setShader(new LinearGradient(inL, inT + inSz, inL, inT + inSz - sh * 0.55f, 0x24000000, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL, inT + inSz - sh * 0.55f, inL + inSz, inT + inSz, p);
        p.setShader(new LinearGradient(inL + inSz, inT, inL + inSz - sh * 0.55f, inT, 0x24000000, 0x00000000, Shader.TileMode.CLAMP)); c.drawRect(inL + inSz - sh * 0.55f, inT, inL + inSz, inT + inSz, p);
        p.setShader(null);
        c.restore();

        // Crisp recessed felt perimeter wall
        s.setColor(0xFF062113); s.setStrokeWidth(Math.max(1.8f, sz * 0.0046f)); c.drawRoundRect(play, innerRad, innerRad, s);

        // Engraved brushed-brass coordinates (A-H, 1-8) along walnut border rails
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize(Math.max(8.5f, frame * 0.42f));
        for (int i = 0; i < 8; i++) {
            String file = String.valueOf((char) ('A' + i)), rank = String.valueOf(i + 1);
            float fx = inL + i * sq + sq * 0.5f, fy = sz - frame * 0.28f, rx = frame * 0.46f, ry = inT + i * sq + sq * 0.58f;
            tp.setColor(0xAA0C0602); c.drawText(file, fx + 0.8f, fy + 0.8f, tp); c.drawText(rank, rx + 0.8f, ry + 0.8f, tp);
            tp.setColor(0xFFE6C88B); c.drawText(file, fx, fy, tp); c.drawText(rank, rx, ry, tp);
        }
    }

    private static void drawWoodRail(Canvas c, Paint p, Paint s, float[] pts, Shader grad, boolean horiz, float sz, float frame) {
        Path rail = new Path(); rail.moveTo(pts[0], pts[1]); rail.lineTo(pts[2], pts[3]); rail.lineTo(pts[4], pts[5]); rail.lineTo(pts[6], pts[7]); rail.close();
        p.setShader(grad); c.drawPath(rail, p); p.setShader(null);
        c.save(); c.clipPath(rail);
        s.setColor(0x26120804); s.setStrokeWidth(Math.max(1f, sz * 0.0022f));
        for (int i = 0; i < 10; i++) {
            float off = (i + 0.4f) * (frame / 10f);
            if (horiz) { float y = (pts[1] == 0 ? 0 : sz - frame) + off; c.drawLine(0, y, sz, y, s); }
            else { float x = (pts[0] == 0 ? 0 : sz - frame) + off; c.drawLine(x, 0, x, sz, s); }
        }
        c.restore();
    }

    // ==================== HYPER-REALISTIC 3D DUAL-FACED RESIN DISC CACHES ====================

    private void rebuildDiscCaches(int sqPx) {
        cachedDiscPx = sqPx; int bmpSz = Math.max(48, Math.round(sqPx * 1.12f));
        for (int i = 0; i < 2; i++) {
            if (discCache[i] != null && !discCache[i].isRecycled()) discCache[i].recycle();
            Bitmap bmp = Bitmap.createBitmap(bmpSz, bmpSz, Bitmap.Config.ARGB_8888);
            drawRealisticDisc(new Canvas(bmp), i == 0, bmpSz * 0.5f, bmpSz * 0.5f, bmpSz * 0.42f);
            discCache[i] = bmp;
        }
    }

    /** Renders a sculpted 3D double-sided Othello resin disc (Black Onyx / Warm Ivory) with raised rim, concave dish & opposite-face underside peek. */
    private static void drawRealisticDisc(Canvas c, boolean isBlack, float cx, float cy, float r) {
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE); s.setStrokeCap(Paint.Cap.ROUND);
        RectF ov = new RectF();

        // Signature two-tone physical Othello disc underside peeking slightly along bottom-right edge
        f.setColor(isBlack ? 0xFFCAC4B6 : 0xFF1C2029); c.drawCircle(cx + r * 0.045f, cy + r * 0.055f, r * 0.99f, f);

        if (isBlack) { // GLOSSY BLACK ONYX RESIN FACE
            f.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.34f, r * 1.50f,
                    new int[]{0xFF60687C, 0xFF282D38, 0xFF13161D, 0xFF08090D}, new float[]{0f, 0.35f, 0.74f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f);
            // Slightly concave center dish catches light on the opposite (bottom-right) slope
            f.setShader(new RadialGradient(cx + r * 0.24f, cy + r * 0.24f, r * 1.05f,
                    new int[]{0xFF394050, 0xFF181B23, 0xFF0B0D12}, new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.74f, f); f.setShader(null);

            drawDishGroove(c, s, cx, cy, r * 0.74f, r * 0.072f, 0xCC050609, 0x88AAB6CF);
            drawDishGroove(c, s, cx, cy, r * 0.48f, r * 0.042f, 0x66050609, 0x448E99B0);
            s.setColor(0xFF050609); s.setStrokeWidth(Math.max(1.1f, r * 0.065f)); c.drawCircle(cx, cy, r * 0.97f, s);
        } else { // WARM POLISHED IVORY RESIN FACE
            f.setShader(new RadialGradient(cx - r * 0.34f, cy - r * 0.34f, r * 1.50f,
                    new int[]{0xFFFFFFFF, 0xFFF7F4EC, 0xFFE2DDD0, 0xFFB8B2A3}, new float[]{0f, 0.38f, 0.78f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r, f);
            // Concave molded dish interior shading
            f.setShader(new RadialGradient(cx + r * 0.24f, cy + r * 0.24f, r * 1.05f,
                    new int[]{0xFFFFFFFF, 0xFFEDE9DD, 0xFFD0CABB}, new float[]{0f, 0.56f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, r * 0.74f, f); f.setShader(null);

            drawDishGroove(c, s, cx, cy, r * 0.74f, r * 0.072f, 0x779B9484, 0xEEFFFFFF);
            drawDishGroove(c, s, cx, cy, r * 0.48f, r * 0.042f, 0x449B9484, 0xAAFFFFFF);
            s.setColor(0xFF8A8375); s.setStrokeWidth(Math.max(1.1f, r * 0.065f)); c.drawCircle(cx, cy, r * 0.97f, s);
        }

        // Glossy top-left molded bevel specular crescent
        ov.set(cx - r * 0.87f, cy - r * 0.87f, cx + r * 0.87f, cy + r * 0.87f);
        s.setColor(isBlack ? 0x80DCE6FF : 0xCCFFFFFF); s.setStrokeWidth(Math.max(1f, r * 0.055f));
        c.drawArc(ov, 196f, 74f, false, s);
    }

    private static void drawDishGroove(Canvas c, Paint s, float cx, float cy, float gr, float sw, int darkCol, int hiCol) {
        s.setColor(darkCol); s.setStrokeWidth(Math.max(0.9f, sw)); c.drawCircle(cx, cy, gr, s);
        s.setColor(hiCol); s.setStrokeWidth(Math.max(0.7f, sw * 0.55f));
        c.drawArc(new RectF(cx - gr, cy - gr, cx + gr, cy + gr), 15f, 110f, false, s);
    }

    // ==================== MAIN GAME RENDERING ====================

    public void draw(Canvas c) {
        if (boardRect.width() <= 1f || boardRect.height() <= 1f) return;

        paint.setColor(themeMode == 0 ? 0x3A000000 : 0x5E000000);
        tmpRect.set(boardRect.left + 4f * dp, boardRect.top + 8f * dp, boardRect.right + 5f * dp, boardRect.bottom + 11f * dp);
        c.drawRoundRect(tmpRect, boardRect.width() * 0.044f, boardRect.width() * 0.044f, paint);

        Bitmap bc = boardCache;
        if (bc != null && !bc.isRecycled()) { srcRect.set(0, 0, bc.getWidth(), bc.getHeight()); c.drawBitmap(bc, srcRect, boardRect, bmpPaint); }

        float frame = boardRect.width() * FRAME_FRAC, inL = boardRect.left + frame, inT = boardRect.top + frame;
        float inSz = boardRect.width() - frame * 2f, sq = inSz / 8f; if (sq <= 0f) return;

        // 1. Subtle golden inlay highlight on last placed square
        if (lastR >= 0 && lastC >= 0) {
            float sx = inL + lastC * sq, sy = inT + lastR * sq;
            paint.setColor(0x2AFACC15); tmpRect.set(sx + 1.5f * dp, sy + 1.5f * dp, sx + sq - 1.5f * dp, sy + sq - 1.5f * dp);
            c.drawRoundRect(tmpRect, 5f * dp, 5f * dp, paint);
            strokePaint.setColor(0x99FDE047); strokePaint.setStrokeWidth(1.6f * dp); c.drawRoundRect(tmpRect, 5f * dp, 5f * dp, strokePaint);
        }

        // 2. Clean pulsing legal move hints for human turn
        if (!gameOver && !computerThinking && (blackTurn || !vsComputer)) {
            float pulse = 0.88f + 0.12f * (float) Math.sin(hintPulse);
            int hintFill = blackTurn ? 0x3C080C14 : 0x46FFFFFF, hintRing = blackTurn ? 0x99111827 : 0xBBFFFFFF;
            for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++) if (legalGrid[r][col]) {
                float cx = inL + (col + 0.5f) * sq, cy = inT + (r + 0.5f) * sq, hr = sq * 0.185f * pulse;
                paint.setColor(hintFill); c.drawCircle(cx, cy, hr, paint);
                strokePaint.setColor(hintRing); strokePaint.setStrokeWidth(1.6f * dp); c.drawCircle(cx, cy, hr, strokePaint);
            }
        }

        // 3. 3D Dual-Faced Discs with wave-flip & pop-in animations
        for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++) {
            int val = board[r][col]; if (val == 0) continue;
            drawDiscCell(c, val, r, col, inL + (col + 0.5f) * sq, inT + (r + 0.5f) * sq, sq);
        }

        // 4. Scoreboard Pill & Floating Official Rules Notification Toast
        drawScoreboardPill(c);
        if (toastTimer > 0f && !toastText.isEmpty()) {
            textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setTextSize(12.2f * dp);
            float tw = Math.min(boardRect.width() - 24f * dp, textPaint.measureText(toastText) + 28f * dp);
            tmpRect.set(boardRect.centerX() - tw * 0.5f, boardRect.top + 12f * dp, boardRect.centerX() + tw * 0.5f, boardRect.top + 40f * dp);
            paint.setColor(colToastBg); c.drawRoundRect(tmpRect, 14f * dp, 14f * dp, paint);
            textPaint.setColor(colToastText); c.drawText(toastText, tmpRect.centerX(), tmpRect.centerY() + 4.5f * dp, textPaint);
        }
    }

    private void drawDiscCell(Canvas c, int val, int r, int col, float cx, float cy, float sq) {
        float fl = flipAnim[r][col], pl = placeAnim[r][col];
        int showVal = (fl < 0.5f && flipFrom[r][col] != 0) ? flipFrom[r][col] : val;
        float scaleX = 1f, scaleY = 1f, lift = 0f;
        if (fl < 1f && flipDelay[r][col] <= 0f) {
            double theta = fl * Math.PI; scaleX = Math.max(0.06f, Math.abs((float) Math.cos(theta)));
            lift = (float) Math.sin(theta); scaleY = 1f + lift * 0.11f;
        } else if (pl < 1f) {
            float ease = 1f - (1f - pl) * (1f - pl); scaleX = 0.38f + 0.62f * ease; scaleY = scaleX;
        }

        // Dual-layer contact + separating airborne shadow
        float shOffX = sq * (0.06f + lift * 0.09f), shOffY = sq * (0.08f + lift * 0.12f);
        float shRx = sq * 0.41f * scaleX, shRy = sq * 0.41f * scaleY;
        paint.setColor(lift > 0.02f ? 0x3A000000 : 0x5C000000);
        tmpRect.set(cx - shRx + shOffX, cy - shRy + shOffY, cx + shRx + shOffX, cy + shRy + shOffY); c.drawOval(tmpRect, paint);

        // Realistic two-tone Black/Ivory cylindrical edge visible during 3D mid-air flip
        float drawY = cy - lift * sq * 0.16f;
        if (lift > 0.08f) {
            float rimR = sq * 0.42f * scaleY, rimW = rimR * Math.min(1f, scaleX + 0.14f);
            float dir = fl < 0.5f ? 1f : -1f;
            paint.setColor(showVal == 1 ? 0xFFE5E0D3 : 0xFF171B24);
            tmpRect.set(cx - rimW + dir * sq * 0.03f, drawY - rimR, cx + rimW + dir * sq * 0.03f, drawY + rimR);
            c.drawOval(tmpRect, paint);
        }

        Bitmap bmp = discCache[showVal == 1 ? 0 : 1];
        if (bmp != null && !bmp.isRecycled()) {
            float halfW = sq * 0.50f * scaleX, halfH = sq * 0.50f * scaleY;
            tmpRect.set(cx - halfW, drawY - halfH, cx + halfW, drawY + halfH);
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
            RectF active = blackTurn ? leftBox : rightBox;
            paint.setColor(themeMode == 0 ? colPillTile : colDarkPill); c.drawRoundRect(active, subRad, subRad, paint);
            strokePaint.setColor(blackTurn ? 0x9924C965 : 0x994B89F5); strokePaint.setStrokeWidth(1.5f * dp);
            c.drawRoundRect(active, subRad, subRad, strokePaint);
        }

        float discR = Math.min(12f * dp, leftBox.height() * 0.34f);
        drawRealisticDisc(c, true, leftBox.left + discR + 10f * dp, leftBox.centerY(), discR);
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(13f * dp); textPaint.setColor(blackTurn ? colTextPrimary : colTextSecondary);
        c.drawText("Black", leftBox.left + discR * 2f + 16f * dp, leftBox.centerY() + 4.5f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT); textPaint.setTextSize(16f * dp); textPaint.setColor(colTextPrimary);
        c.drawText(String.valueOf(blackCount), leftBox.right - 12f * dp, leftBox.centerY() + 5.5f * dp, textPaint);

        drawRealisticDisc(c, false, rightBox.right - discR - 10f * dp, rightBox.centerY(), discR);
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setTextSize(16f * dp); textPaint.setColor(colTextPrimary);
        c.drawText(String.valueOf(whiteCount), rightBox.left + 12f * dp, rightBox.centerY() + 5.5f * dp, textPaint);
        textPaint.setTextAlign(Paint.Align.RIGHT); textPaint.setTextSize(13f * dp); textPaint.setColor(!blackTurn ? colTextPrimary : colTextSecondary);
        c.drawText(vsComputer ? "Comp" : "White", rightBox.right - discR * 2f - 16f * dp, rightBox.centerY() + 4.5f * dp, textPaint);
    }

    /** Renders a realistic miniature walnut-and-felt Othello board with 3D dual-faced discs for the Hub card. */
    public static void drawMiniPreview(Canvas c, RectF r, float dp) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG); s.setStyle(Paint.Style.STROKE);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, new int[]{0xFF6B4830, 0xFF3A2315, 0xFF1A0F08}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, 14f * dp, 14f * dp, p); p.setShader(null);

        float ins = r.width() * 0.09f; RectF play = new RectF(r.left + ins, r.top + ins, r.right - ins, r.bottom - ins);
        p.setShader(new RadialGradient(play.centerX() - play.width() * 0.14f, play.centerY() - play.height() * 0.14f, play.width() * 0.85f,
                0xFF239159, 0xFF0A3D22, Shader.TileMode.CLAMP));
        c.drawRoundRect(play, 8f * dp, 8f * dp, p); p.setShader(null);

        float sq = play.width() / 4f; s.setColor(0xAA062616); s.setStrokeWidth(1.2f * dp);
        for (int i = 1; i < 4; i++) {
            c.drawLine(play.left + i * sq, play.top, play.left + i * sq, play.bottom, s);
            c.drawLine(play.left, play.top + i * sq, play.right, play.top + i * sq, s);
        }
        float dr = sq * 0.36f; int[][] centers = {{1,1,0},{2,2,0},{1,2,1},{2,1,1}};
        for (int[] ct : centers) {
            float dx = play.left + (ct[1] + 0.5f) * sq, dy = play.top + (ct[0] + 0.5f) * sq;
            p.setColor(0x52000000); c.drawCircle(dx + 1.4f * dp, dy + 1.8f * dp, dr, p);
            drawRealisticDisc(c, ct[2] == 1, dx, dy, dr);
        }
        s.setColor(0xAAD5B16D); s.setStrokeWidth(1.1f * dp);
        c.drawRoundRect(new RectF(play.left - 1f * dp, play.top - 1f * dp, play.right + 1f * dp, play.bottom + 1f * dp), 9f * dp, 9f * dp, s);
    }
}