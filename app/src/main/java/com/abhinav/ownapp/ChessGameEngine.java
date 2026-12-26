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

/** Standalone Realistic Chess Engine & Renderer with Mitered Wood Board & Marble-Veined Staunton Pieces. */
@SuppressWarnings("SpellCheckingInspection")
public class ChessGameEngine {

    public interface Callback {
        void onPlayWoodMove(); void onPlayCapture(); void onPlayCheck(); void onPlayWin();
        void onVibrate(int ms); void onGameOver(String title, String scoreText, boolean victory); void onRequestInvalidate();
    }

    private static final class Move {
        final int fr, fc, tr, tc; int promoPiece; boolean isEnPassant, isCastleKingside, isCastleQueenside;
        Move(int fr, int fc, int tr, int tc) { this.fr = fr; this.fc = fc; this.tr = tr; this.tc = tc; }
    }

    private static final int[][] PST_PAWN = {
            {0,0,0,0,0,0,0,0}, {50,50,50,50,50,50,50,50}, {12,12,22,32,32,22,12,12}, {6,6,12,26,26,12,6,6},
            {0,0,4,22,22,4,0,0}, {5,-4,-8,0,0,-8,-4,5}, {5,10,10,-20,-20,10,10,5}, {0,0,0,0,0,0,0,0}
    };
    private static final int[][] PST_KNIGHT = {
            {-45,-35,-25,-25,-25,-25,-35,-45}, {-35,-15,0,4,4,0,-15,-35}, {-25,4,14,18,18,14,4,-25}, {-25,6,16,22,22,16,6,-25},
            {-25,2,16,22,22,16,2,-25}, {-25,6,12,16,16,12,6,-25}, {-35,-15,0,6,6,0,-15,-35}, {-45,-30,-25,-25,-25,-25,-30,-45}
    };
    private static final int[][] PST_BISHOP = {
            {-20,-10,-10,-10,-10,-10,-10,-20}, {-10,4,0,0,0,0,4,-10}, {-10,6,10,12,12,10,6,-10}, {-10,4,10,14,14,10,4,-10},
            {-10,2,12,14,14,12,2,-10}, {-10,10,10,12,12,10,10,-10}, {-10,6,0,0,0,0,6,-10}, {-20,-10,-10,-10,-10,-10,-10,-20}
    };
    private static final int[][] PST_ROOK = {
            {0,0,2,4,4,2,0,0}, {6,12,12,12,12,12,12,6}, {-4,0,0,0,0,0,0,-4}, {-4,0,0,0,0,0,0,-4},
            {-4,0,0,0,0,0,0,-4}, {-4,0,0,0,0,0,0,-4}, {-4,0,0,0,0,0,0,-4}, {0,0,4,10,10,4,0,0}
    };
    private static final int[][] PST_QUEEN = {
            {-20,-10,-10,-5,-5,-10,-10,-20}, {-10,0,0,0,0,0,0,-10}, {-10,0,6,6,6,6,0,-10}, {-5,0,6,8,8,6,0,-5},
            {0,0,6,8,8,6,0,-5}, {-10,4,6,6,6,6,0,-10}, {-10,0,4,0,0,0,0,-10}, {-20,-10,-10,-5,-5,-10,-10,-20}
    };
    private static final int[][] PST_KING = {
            {-30,-40,-40,-50,-50,-40,-40,-30}, {-30,-40,-40,-50,-50,-40,-40,-30}, {-30,-40,-40,-50,-50,-40,-40,-30}, {-30,-40,-40,-50,-50,-40,-40,-30},
            {-20,-30,-30,-40,-40,-30,-30,-20}, {-10,-20,-20,-20,-20,-20,-20,-10}, {18,20,0,0,0,0,20,18}, {20,32,12,0,0,12,32,20}
    };

    private static final float FRAME_FRAC = 0.068f;
    private final float dp; private final Callback callback;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int colCard = 0xFF262A34, colCardBorder = 0xFF343946, colTextPrimary = Color.WHITE;
    private int colTextSecondary = 0xFFA0A9BC, colPillTile = 0xFFDCE4FF, colDimScrim = 0xB8090C12;

    private final RectF boardRect = new RectF(), tmpRect = new RectF(); private final Rect srcRect = new Rect();
    private final RectF[] promoButtons = {new RectF(), new RectF(), new RectF(), new RectF()};
    private Bitmap boardCache; private int cachedBoardPx = -1, cachedPiecePx = -1;
    private final Bitmap[] pieceCache = new Bitmap[13];

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG), textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final int[][] board = new int[8][8];
    private boolean vsAI = true, whiteTurn = true, aiThinking, gameOver, promotionPending;
    private boolean wCastleK = true, wCastleQ = true, bCastleK = true, bCastleQ = true;
    private int selR = -1, selC = -1, lastFR = -1, lastFC = -1, lastTR = -1, lastTC = -1, epRow = -1, epCol = -1, moveCount;
    private volatile int sessionId;

    private float animProgress = 1f, checkPulse; private int animPiece, animFR, animFC, animTR, animTC;
    private Move pendingPromoMove;
    private final List<Move> legalMoves = new ArrayList<>(), selectedMoves = new ArrayList<>();
    private final List<Integer> capturedByWhite = new ArrayList<>(), capturedByBlack = new ArrayList<>();

    public ChessGameEngine(float dp, Callback callback) {
        this.dp = dp; this.callback = callback;
        strokePaint.setStyle(Paint.Style.STROKE); strokePaint.setStrokeCap(Paint.Cap.ROUND); strokePaint.setStrokeJoin(Paint.Join.ROUND);
        textPaint.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
    }

    public void setThemeColors(int card, int border, int textPrimary, int textSecondary, int pillTile, int dimScrim) {
        this.colCard = card; this.colCardBorder = border; this.colTextPrimary = textPrimary;
        this.colTextSecondary = textSecondary; this.colPillTile = pillTile; this.colDimScrim = dimScrim;
    }

    public void setVsAI(boolean vsAI) { this.vsAI = vsAI; }
    public boolean isPromotionPending() { return promotionPending; }
    public void cancelPromotion() { promotionPending = false; pendingPromoMove = null; }
    public void update(float dt) { if (animProgress < 1f) animProgress = Math.min(1f, animProgress + dt * 5.6f); checkPulse += dt * 4.2f; }

    public void setBoardRect(RectF rect) {
        if (rect == null || rect.width() <= 1f || rect.height() <= 1f) return;
        boardRect.set(rect);
        float prSz = 58f * dp, prGap = 10f * dp, prL = boardRect.centerX() - (prSz * 4f + prGap * 3f) * 0.5f, prT = boardRect.centerY() - prSz * 0.5f;
        for (int i = 0; i < 4; i++) { float l = prL + i * (prSz + prGap); promoButtons[i].set(l, prT, l + prSz, prT + prSz); }
        int bPx = Math.max(128, Math.round(boardRect.width()));
        if (Math.abs(bPx - cachedBoardPx) > 4) rebuildBoardCache(bPx);
        int sqPx = Math.max(40, Math.round((boardRect.width() * (1f - FRAME_FRAC * 2f)) / 8f));
        if (Math.abs(sqPx - cachedPiecePx) > 3) rebuildPieceCaches(sqPx);
    }

    public void start() {
        sessionId++; gameOver = false; promotionPending = false; aiThinking = false; pendingPromoMove = null;
        whiteTurn = true; selR = selC = lastFR = lastFC = lastTR = lastTC = epRow = epCol = -1;
        wCastleK = wCastleQ = bCastleK = bCastleQ = true; moveCount = 0; animProgress = 1f; animPiece = 0;
        capturedByWhite.clear(); capturedByBlack.clear();
        int[] back = {4, 2, 3, 5, 6, 3, 2, 4};
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++)
            board[r][c] = r == 0 ? -back[c] : (r == 1 ? -1 : (r == 6 ? 1 : (r == 7 ? back[c] : 0)));
        refreshLegalMoves(); callback.onRequestInvalidate();
    }

    public String getHudStatusText() {
        if (aiThinking) return "Computer is Thinking...";
        String turn = whiteTurn ? "White's Turn" : (vsAI ? "Black (Comp)" : "Black's Turn");
        return isKingInCheck(board, whiteTurn) ? (turn + " • Check!") : turn;
    }

    public void release() {
        sessionId++; mainHandler.removeCallbacksAndMessages(null);
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        boardCache = null; cachedBoardPx = -1;
        for (int i = 0; i < pieceCache.length; i++) {
            if (pieceCache[i] != null && !pieceCache[i].isRecycled()) pieceCache[i].recycle();
            pieceCache[i] = null;
        }
        cachedPiecePx = -1;
    }

    // ==================== INPUT & MOVE EXECUTION ====================

    public void handleTouch(float x, float y) {
        if (aiThinking || gameOver) return;
        if (promotionPending && pendingPromoMove != null) {
            int[] choices = {5, 4, 3, 2};
            for (int i = 0; i < 4; i++) if (promoButtons[i].contains(x, y)) {
                pendingPromoMove.promoPiece = choices[i]; promotionPending = false;
                Move mv = pendingPromoMove; pendingPromoMove = null; executeMove(mv); return;
            }
            return;
        }
        float frame = boardRect.width() * FRAME_FRAC, inL = boardRect.left + frame, inT = boardRect.top + frame;
        float inSz = boardRect.width() - frame * 2f, sq = inSz / 8f;
        if (sq <= 0f || x < inL || x >= inL + inSz || y < inT || y >= inT + inSz) { selR = selC = -1; selectedMoves.clear(); return; }
        int col = (int) ((x - inL) / sq), row = (int) ((y - inT) / sq);
        if (!inBounds(row, col)) return;

        for (int i = 0; i < selectedMoves.size(); i++) {
            Move m = selectedMoves.get(i);
            if (m.tr == row && m.tc == col) {
                if (Math.abs(board[m.fr][m.fc]) == 1 && (m.tr == 0 || m.tr == 7)) {
                    pendingPromoMove = m; promotionPending = true; callback.onVibrate(16); return;
                }
                executeMove(m); return;
            }
        }
        int tapped = board[row][col];
        if ((whiteTurn && tapped > 0) || (!whiteTurn && tapped < 0)) {
            selR = row; selC = col; selectedMoves.clear();
            for (Move m : legalMoves) if (m.fr == row && m.fc == col) selectedMoves.add(m);
            callback.onVibrate(14);
        } else { selR = selC = -1; selectedMoves.clear(); }
    }

    private void executeMove(Move m) {
        int piece = board[m.fr][m.fc], target = board[m.tr][m.tc];
        if (m.isEnPassant) {
            int cap = board[m.fr][m.tc]; board[m.fr][m.tc] = 0;
            if (cap < 0) capturedByWhite.add(-cap); else if (cap > 0) capturedByBlack.add(cap);
        } else if (target != 0) { if (target < 0) capturedByWhite.add(-target); else capturedByBlack.add(target); }

        board[m.fr][m.fc] = 0;
        board[m.tr][m.tc] = m.promoPiece != 0 ? (piece > 0 ? m.promoPiece : -m.promoPiece) : piece;
        if (m.isCastleKingside) { board[m.tr][5] = board[m.tr][7]; board[m.tr][7] = 0; }
        else if (m.isCastleQueenside) { board[m.tr][3] = board[m.tr][0]; board[m.tr][0] = 0; }

        if (piece == 6) { wCastleK = false; wCastleQ = false; } if (piece == -6) { bCastleK = false; bCastleQ = false; }
        if ((m.fr == 7 && m.fc == 7) || (m.tr == 7 && m.tc == 7)) wCastleK = false;
        if ((m.fr == 7 && m.fc == 0) || (m.tr == 7 && m.tc == 0)) wCastleQ = false;
        if ((m.fr == 0 && m.fc == 7) || (m.tr == 0 && m.tc == 7)) bCastleK = false;
        if ((m.fr == 0 && m.fc == 0) || (m.tr == 0 && m.tc == 0)) bCastleQ = false;

        if (Math.abs(piece) == 1 && Math.abs(m.tr - m.fr) == 2) { epRow = (m.fr + m.tr) / 2; epCol = m.fc; } else epRow = epCol = -1;
        animPiece = board[m.tr][m.tc]; animFR = m.fr; animFC = m.fc; animTR = m.tr; animTC = m.tc; animProgress = 0f;
        lastFR = m.fr; lastFC = m.fc; lastTR = m.tr; lastTC = m.tc; selR = selC = -1; selectedMoves.clear(); moveCount++; whiteTurn = !whiteTurn;
        refreshLegalMoves();

        boolean inCheck = isKingInCheck(board, whiteTurn);
        if (inCheck) { callback.onPlayCheck(); callback.onVibrate(30); }
        else if (target != 0 || m.isEnPassant) { callback.onPlayCapture(); callback.onVibrate(24); }
        else { callback.onPlayWoodMove(); callback.onVibrate(14); }

        if (legalMoves.isEmpty()) {
            gameOver = true; String title = inCheck ? "Checkmate" : "Stalemate";
            String score = inCheck ? ((whiteTurn ? "Black" : "White") + " Wins  •  Moves: " + moveCount) : ("Draw  •  Moves: " + moveCount);
            callback.onPlayWin(); callback.onGameOver(title, score, inCheck && (!whiteTurn || !vsAI)); return;
        }
        if (isInsufficientMaterial(board)) { gameOver = true; callback.onGameOver("Draw", "Insufficient Material  •  Moves: " + moveCount, false); return; }
        if (vsAI && !whiteTurn) { aiThinking = true; final int runId = sessionId; mainHandler.postDelayed(() -> runAiAsync(runId), 280); }
    }

    // ==================== CHESS RULES & ALPHA-BETA AI ====================

    private void runAiAsync(final int runId) {
        if (runId != sessionId || gameOver || whiteTurn) { aiThinking = false; return; }
        final int[][] snap = copyBoard(board);
        final boolean wk = wCastleK, wq = wCastleQ, bk = bCastleK, bq = bCastleQ; final int epr = epRow, epc = epCol;
        new Thread(() -> {
            Move best = findBestMove(snap, wk, wq, bk, bq, epr, epc);
            mainHandler.post(() -> {
                aiThinking = false;
                if (runId == sessionId && !gameOver && !whiteTurn && best != null) { executeMove(best); callback.onRequestInvalidate(); }
            });
        }, "").start();
    }

    private static Move findBestMove(int[][] b, boolean wk, boolean wq, boolean bk, boolean bq, int epr, int epc) {
        List<Move> moves = generateLegalMoves(b, false, wk, wq, bk, bq, epr, epc);
        if (moves.isEmpty()) return null;
        moves.sort((a, c) -> Integer.compare(scoreMoveOrdering(b, c), scoreMoveOrdering(b, a)));
        Random r = new Random(); Move best = moves.get(0); int bestVal = Integer.MAX_VALUE, alpha = -1000000, beta = 1000000;
        for (Move m : moves) {
            int[][] nx = copyBoard(b); applySimpleMove(nx, m);
            int val = minimax(nx, 2, alpha, beta, true) + r.nextInt(7) - 3;
            if (val < bestVal) { bestVal = val; best = m; }
            beta = Math.min(beta, bestVal);
        }
        return best;
    }

    private static int scoreMoveOrdering(int[][] b, Move m) {
        int victim = Math.abs(b[m.tr][m.tc]), attacker = Math.abs(b[m.fr][m.fc]);
        int s = victim > 0 ? (victim * 10 - attacker + 100) : 0;
        if (m.promoPiece != 0) s += 90; if (m.isCastleKingside || m.isCastleQueenside) s += 35; return s;
    }

    private static int minimax(int[][] b, int depth, int alpha, int beta, boolean white) {
        if (depth == 0) return evaluateBoard(b);
        List<Move> moves = generateLegalMoves(b, white, false, false, false, false, -1, -1);
        if (moves.isEmpty()) return isKingInCheck(b, white) ? (white ? -90000 - depth * 100 : 90000 + depth * 100) : 0;
        moves.sort((a, c) -> Integer.compare(scoreMoveOrdering(b, c), scoreMoveOrdering(b, a)));
        int best = white ? -1000000 : 1000000;
        for (Move m : moves) {
            int[][] nx = copyBoard(b); applySimpleMove(nx, m); int ev = minimax(nx, depth - 1, alpha, beta, !white);
            if (white) { if (ev > best) best = ev; if (ev > alpha) alpha = ev; } else { if (ev < best) best = ev; if (ev < beta) beta = ev; }
            if (beta <= alpha) break;
        }
        return best;
    }

    private static int evaluateBoard(int[][] b) {
        final int[] vals = {0, 100, 320, 330, 500, 900, 20000}; int score = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int p = b[r][c]; if (p == 0) continue;
            int t = Math.abs(p), pr = p > 0 ? r : (7 - r);
            int pst = t == 1 ? PST_PAWN[pr][c] : t == 2 ? PST_KNIGHT[pr][c] : t == 3 ? PST_BISHOP[pr][c]
                    : t == 4 ? PST_ROOK[pr][c] : t == 5 ? PST_QUEEN[pr][c] : PST_KING[pr][c];
            score += p > 0 ? (vals[t] + pst) : -(vals[t] + pst);
        }
        return score;
    }

    private void refreshLegalMoves() {
        legalMoves.clear(); legalMoves.addAll(generateLegalMoves(board, whiteTurn, wCastleK, wCastleQ, bCastleK, bCastleQ, epRow, epCol));
    }

    private static List<Move> generateLegalMoves(int[][] b, boolean white, boolean wk, boolean wq, boolean bk, boolean bq, int epr, int epc) {
        List<Move> pseudo = new ArrayList<>(); int sign = white ? 1 : -1;
        int[][] nJumps = {{-2,-1},{-2,1},{-1,-2},{-1,2},{1,-2},{1,2},{2,-1},{2,1}};
        int[][] bDirs = {{-1,-1},{-1,1},{1,-1},{1,1}}, rDirs = {{-1,0},{1,0},{0,-1},{0,1}};
        int[][] qDirs = {{-1,-1},{-1,1},{1,-1},{1,1},{-1,0},{1,0},{0,-1},{0,1}};
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int p = b[r][c]; if (p * sign <= 0) continue; int t = Math.abs(p);
            if (t == 1) {
                int dir = white ? -1 : 1, startR = white ? 6 : 1, nr = r + dir;
                if (inBounds(nr, c) && b[nr][c] == 0) {
                    addPawnMove(pseudo, r, c, nr, c);
                    if (r == startR && b[r + 2 * dir][c] == 0) pseudo.add(new Move(r, c, r + 2 * dir, c));
                }
                for (int dc = -1; dc <= 1; dc += 2) {
                    int nc = c + dc;
                    if (inBounds(nr, nc)) {
                        if (b[nr][nc] * sign < 0) addPawnMove(pseudo, r, c, nr, nc);
                        else if (nr == epr && nc == epc) { Move ep = new Move(r, c, nr, nc); ep.isEnPassant = true; pseudo.add(ep); }
                    }
                }
            } else if (t == 2) {
                for (int[] j : nJumps) { int nr = r + j[0], nc = c + j[1]; if (inBounds(nr, nc) && b[nr][nc] * sign <= 0) pseudo.add(new Move(r, c, nr, nc)); }
            } else if (t == 3 || t == 4 || t == 5) {
                for (int[] d : (t == 3 ? bDirs : (t == 4 ? rDirs : qDirs))) {
                    int nr = r + d[0], nc = c + d[1];
                    while (inBounds(nr, nc)) {
                        if (b[nr][nc] == 0) pseudo.add(new Move(r, c, nr, nc));
                        else { if (b[nr][nc] * sign < 0) pseudo.add(new Move(r, c, nr, nc)); break; }
                        nr += d[0]; nc += d[1];
                    }
                }
            } else if (t == 6) {
                for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++) {
                    if ((dr != 0 || dc != 0) && inBounds(r + dr, c + dc) && b[r + dr][c + dc] * sign <= 0) pseudo.add(new Move(r, c, r + dr, c + dc));
                }
                int hr = white ? 7 : 0;
                if (r == hr && c == 4 && !isSquareAttacked(b, hr, 4, !white)) {
                    if ((white ? wk : bk) && b[hr][5] == 0 && b[hr][6] == 0 && b[hr][7] == sign * 4
                            && !isSquareAttacked(b, hr, 5, !white) && !isSquareAttacked(b, hr, 6, !white)) {
                        Move cm = new Move(hr, 4, hr, 6); cm.isCastleKingside = true; pseudo.add(cm);
                    }
                    if ((white ? wq : bq) && b[hr][3] == 0 && b[hr][2] == 0 && b[hr][1] == 0 && b[hr][0] == sign * 4
                            && !isSquareAttacked(b, hr, 3, !white) && !isSquareAttacked(b, hr, 2, !white)) {
                        Move cm = new Move(hr, 4, hr, 2); cm.isCastleQueenside = true; pseudo.add(cm);
                    }
                }
            }
        }
        List<Move> legal = new ArrayList<>();
        for (Move m : pseudo) { int[][] test = copyBoard(b); applySimpleMove(test, m); if (!isKingInCheck(test, white)) legal.add(m); }
        return legal;
    }

    private static void addPawnMove(List<Move> list, int fr, int fc, int tr, int tc) {
        Move m = new Move(fr, fc, tr, tc); if (tr == 0 || tr == 7) m.promoPiece = 5; list.add(m);
    }

    private static void applySimpleMove(int[][] b, Move m) {
        int p = b[m.fr][m.fc]; if (m.isEnPassant) b[m.fr][m.tc] = 0; b[m.fr][m.fc] = 0;
        b[m.tr][m.tc] = m.promoPiece != 0 ? (p > 0 ? m.promoPiece : -m.promoPiece) : p;
        if (m.isCastleKingside) { b[m.tr][5] = b[m.tr][7]; b[m.tr][7] = 0; } else if (m.isCastleQueenside) { b[m.tr][3] = b[m.tr][0]; b[m.tr][0] = 0; }
    }

    private static boolean isKingInCheck(int[][] b, boolean whiteKing) {
        int target = whiteKing ? 6 : -6;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if (b[r][c] == target) return isSquareAttacked(b, r, c, !whiteKing);
        return false;
    }

    private static boolean isSquareAttacked(int[][] b, int r, int c, boolean byWhite) {
        int atk = byWhite ? 1 : -1, pRow = byWhite ? r + 1 : r - 1;
        if ((inBounds(pRow, c - 1) && b[pRow][c - 1] == atk) || (inBounds(pRow, c + 1) && b[pRow][c + 1] == atk)) return true;
        for (int[] j : new int[][]{{-2,-1},{-2,1},{-1,-2},{-1,2},{1,-2},{1,2},{2,-1},{2,1}})
            if (inBounds(r + j[0], c + j[1]) && b[r + j[0]][c + j[1]] == atk * 2) return true;
        for (int dr = -1; dr <= 1; dr++) for (int dc = -1; dc <= 1; dc++)
            if ((dr != 0 || dc != 0) && inBounds(r + dr, c + dc) && b[r + dr][c + dc] == atk * 6) return true;
        for (int[] d : new int[][]{{-1,0},{1,0},{0,-1},{0,1}}) {
            int nr = r + d[0], nc = c + d[1];
            while (inBounds(nr, nc)) { int p = b[nr][nc]; if (p != 0) { if (p == atk * 4 || p == atk * 5) return true; break; } nr += d[0]; nc += d[1]; }
        }
        for (int[] d : new int[][]{{-1,-1},{-1,1},{1,-1},{1,1}}) {
            int nr = r + d[0], nc = c + d[1];
            while (inBounds(nr, nc)) { int p = b[nr][nc]; if (p != 0) { if (p == atk * 3 || p == atk * 5) return true; break; } nr += d[0]; nc += d[1]; }
        }
        return false;
    }

    private static boolean isInsufficientMaterial(int[][] b) {
        int count = 0, minors = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            int t = Math.abs(b[r][c]); if (t == 0 || t == 6) continue;
            count++; if (t == 2 || t == 3) minors++; else return false;
        }
        return count == 0 || (count == 1 && minors == 1);
    }

    private static int[][] copyBoard(int[][] src) { int[][] dst = new int[8][8]; for (int r = 0; r < 8; r++) System.arraycopy(src[r], 0, dst[r], 0, 8); return dst; }
    private static boolean inBounds(int r, int c) { return r >= 0 && r < 8 && c >= 0 && c < 8; }
    private static int shiftRgb(int col, int d) {
        return Color.argb(255, Math.max(0, Math.min(255, Color.red(col) + d)), Math.max(0, Math.min(255, Color.green(col) + d)), Math.max(0, Math.min(255, Color.blue(col) + d)));
    }

    // ==================== REALISTIC SUNLIT MITERED WOOD BOARD ====================

    private void rebuildBoardCache(int sizePx) {
        if (boardCache != null && !boardCache.isRecycled()) boardCache.recycle();
        cachedBoardPx = sizePx; boardCache = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(boardCache); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        float sz = sizePx, frame = sz * FRAME_FRAC, inL = frame, inT = frame, inSz = sz - frame * 2f, sq = inSz / 8f;

        // 1. Four 45-degree mitered cherry/mahogany frame bevels lit from top-left
        drawFrameRail(c, p, s, new float[]{0,0, sz,0, inL+inSz,inT, inL,inT},
                new LinearGradient(0, 0, sz, frame, new int[]{0xFFF4CA98, 0xFFD0834A, 0xFFA55828}, null, Shader.TileMode.CLAMP), true, sz, frame);
        drawFrameRail(c, p, s, new float[]{0,0, inL,inT, inL,inT+inSz, 0,sz},
                new LinearGradient(0, 0, frame, sz, new int[]{0xFFEDBC86, 0xFFC8783E, 0xFF93481E}, null, Shader.TileMode.CLAMP), false, sz, frame);
        drawFrameRail(c, p, s, new float[]{sz,0, sz,sz, inL+inSz,inT+inSz, inL+inSz,inT},
                new LinearGradient(inL+inSz, 0, sz, sz, new int[]{0xFFA85A2B, 0xFF723112, 0xFF421706}, null, Shader.TileMode.CLAMP), false, sz, frame);
        drawFrameRail(c, p, s, new float[]{0,sz, inL,inT+inSz, inL+inSz,inT+inSz, sz,sz},
                new LinearGradient(0, inT+inSz, sz, sz, new int[]{0xFF8C441D, 0xFF56220C, 0xFF2B0E04}, null, Shader.TileMode.CLAMP), true, sz, frame);

        // Crisp miter corner seams & outer studio rim highlight/shadow
        s.setColor(0x88240C03); s.setStrokeWidth(Math.max(1.2f, sz * 0.0026f));
        c.drawLine(0, 0, inL, inT, s); c.drawLine(sz, 0, inL + inSz, inT, s);
        c.drawLine(0, sz, inL, inT + inSz, s); c.drawLine(sz, sz, inL + inSz, inT + inSz, s);
        s.setColor(0x99FFF0D6); s.setStrokeWidth(Math.max(1.8f, sz * 0.0045f));
        c.drawLine(1, 1, sz - 1, 1, s); c.drawLine(1, 1, 1, sz - 1, s);
        s.setColor(0xAA160602); c.drawLine(sz - 1, 1, sz - 1, sz - 1, s); c.drawLine(1, sz - 1, sz - 1, sz - 1, s);

        // 2. Classic recessed double maple inlay molding framing the 8x8 playing grid
        float pad1 = sz * 0.011f, pad2 = sz * 0.0045f;
        s.setColor(0xFF261006); s.setStrokeWidth(Math.max(2.2f, sz * 0.006f));
        c.drawRect(inL - pad1, inT - pad1, inL + inSz + pad1, inT + inSz + pad1, s);
        s.setColor(0xFFF2E0BE); s.setStrokeWidth(Math.max(2f, sz * 0.0062f));
        c.drawRect(inL - pad2, inT - pad2, inL + inSz + pad2, inT + inSz + pad2, s);
        s.setColor(0xFF2B1409); s.setStrokeWidth(Math.max(1.4f, sz * 0.0034f));
        c.drawRect(inL - 0.5f, inT - 0.5f, inL + inSz + 0.5f, inT + inSz + 0.5f, s);

        // 3. Handcrafted Cream Maple (light) & Deep Espresso Walnut (dark) 8x8 wooden squares
        Path grain = new Path();
        for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++) {
            float sx = inL + col * sq, sy = inT + r * sq; boolean light = (r + col) % 2 == 0;
            Random rng = new Random(r * 37L + col * 101L + 777L); int shift = rng.nextInt(9) - 4;
            int c1 = shiftRgb(light ? 0xFFF7E8C9 : 0xFF422214, shift), c2 = shiftRgb(light ? 0xFFE2C89E : 0xFF28130B, shift);
            p.setShader(new LinearGradient(sx, sy, sx + sq, sy + sq, c1, c2, Shader.TileMode.CLAMP));
            c.drawRect(sx, sy, sx + sq, sy + sq, p); p.setShader(null);

            c.save(); c.clipRect(sx, sy, sx + sq, sy + sq);
            s.setColor(light ? 0x1E9A6E3B : 0x28140702); s.setStrokeWidth(Math.max(0.9f, sq * 0.020f));
            boolean hGrain = ((r + col) % 2 == 0);
            for (int g = 0; g < 7; g++) {
                grain.reset(); float f = (g + 0.3f + rng.nextFloat() * 0.4f) / 7f, w = (rng.nextFloat() - 0.5f) * sq * 0.12f;
                if (hGrain) { float gy = sy + sq * f; grain.moveTo(sx - 2, gy); grain.quadTo(sx + sq * 0.5f, gy + w, sx + sq + 2, gy - w * 0.4f); }
                else { float gx = sx + sq * f; grain.moveTo(gx, sy - 2); grain.quadTo(gx + w, sy + sq * 0.5f, gx - w * 0.4f, sy + sq + 2); }
                c.drawPath(grain, s);
            }
            // Crisp dark grout seam & subtle micro-bevel edge per square
            s.setColor(light ? 0x28FFFFFF : 0x16C89260); s.setStrokeWidth(Math.max(0.8f, sq * 0.014f));
            c.drawLine(sx + 0.6f, sy + 0.6f, sx + sq - 0.6f, sy + 0.6f, s); c.drawLine(sx + 0.6f, sy + 0.6f, sx + 0.6f, sy + sq - 0.6f, s);
            s.setColor(0x661C0C05); c.drawRect(sx, sy, sx + sq, sy + sq, s);
            c.restore();
        }

        // 4. Directional studio sunlight bloom from upper-left fading into warm shadow at bottom-right
        p.setShader(new RadialGradient(inL + inSz * 0.14f, inT + inSz * 0.12f, inSz * 1.15f,
                new int[]{0x38FFF7E0, 0x12FFEBD0, 0x00000000, 0x340A0401}, new float[]{0f, 0.34f, 0.66f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(inL, inT, inL + inSz, inT + inSz, p); p.setShader(null);

        // 5. Subtle engraved brass coordinates centered along border rails
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD)); tp.setTextAlign(Paint.Align.CENTER);
        tp.setTextSize(Math.max(8.5f, frame * 0.40f));
        for (int i = 0; i < 8; i++) {
            String file = String.valueOf((char) ('a' + i)), rank = String.valueOf(8 - i);
            float fx = inL + i * sq + sq * 0.5f, fy = sz - frame * 0.30f, rx = frame * 0.44f, ry = inT + i * sq + sq * 0.58f;
            tp.setColor(0xAA160702); c.drawText(file, fx + 0.8f, fy + 0.8f, tp); c.drawText(rank, rx + 0.8f, ry + 0.8f, tp);
            tp.setColor(0xFFF0D098); c.drawText(file, fx, fy, tp); c.drawText(rank, rx, ry, tp);
        }
    }

    private static void drawFrameRail(Canvas c, Paint p, Paint s, float[] pts, Shader grad, boolean horiz, float sz, float frame) {
        Path rail = new Path(); rail.moveTo(pts[0], pts[1]); rail.lineTo(pts[2], pts[3]); rail.lineTo(pts[4], pts[5]); rail.lineTo(pts[6], pts[7]); rail.close();
        p.setShader(grad); c.drawPath(rail, p); p.setShader(null);
        c.save(); c.clipPath(rail);
        s.setColor(0x22290E04); s.setStrokeWidth(Math.max(1f, sz * 0.0024f));
        int lines = 18;
        for (int i = 0; i < lines; i++) {
            float pos = (i + 0.5f) * (sz / lines);
            if (horiz) { c.drawLine(0, (pts[1] == 0 ? 0 : sz - frame) + (i % 9) * (frame / 9f), sz, (pts[1] == 0 ? 0 : sz - frame) + (i % 9) * (frame / 9f), s); }
            else { c.drawLine((pts[0] == 0 ? 0 : sz - frame) + (i % 9) * (frame / 9f), 0, (pts[0] == 0 ? 0 : sz - frame) + (i % 9) * (frame / 9f), sz, s); }
            if (pos < 0) break;
        }
        c.restore();
    }

    // ==================== MARBLE-VEINED HIGH-CONTRAST STAUNTON PIECES ====================

    private void rebuildPieceCaches(int sqPx) {
        cachedPiecePx = sqPx; int bmpSz = Math.max(64, Math.round(sqPx * 1.24f));
        for (int code = -6; code <= 6; code++) {
            int idx = code + 6;
            if (pieceCache[idx] != null && !pieceCache[idx].isRecycled()) pieceCache[idx].recycle();
            if (code == 0) { pieceCache[idx] = null; continue; }
            Bitmap bmp = Bitmap.createBitmap(bmpSz, bmpSz, Bitmap.Config.ARGB_8888);
            drawMarbleStauntonPiece(new Canvas(bmp), code, bmpSz * 0.5f, bmpSz * 0.50f, bmpSz * 0.80f);
            pieceCache[idx] = bmp;
        }
    }

    /** Renders crisp ivory/espresso marble-veined 2D-sculpted Staunton pieces with high-contrast outer rims. */
    private static void drawMarbleStauntonPiece(Canvas c, int code, float cx, float cy, float size) {
        boolean isW = code > 0; int type = Math.abs(code); float u = size * 0.5f, sw = Math.max(1.5f, size * 0.036f);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE); stroke.setStrokeCap(Paint.Cap.ROUND); stroke.setStrokeJoin(Paint.Join.ROUND);
        halo.setStyle(Paint.Style.STROKE); halo.setStrokeCap(Paint.Cap.ROUND); halo.setStrokeJoin(Paint.Join.ROUND);

        LinearGradient bodyGrad = new LinearGradient(-u * 0.7f, -u * 0.9f, u * 0.7f, u * 0.9f,
                isW ? new int[]{0xFFFFFEF9, 0xFFF7EBD2, 0xFFE5CEAA, 0xFFD1B387} : new int[]{0xFF422316, 0xFF26120A, 0xFF150905, 0xFF0A0402},
                new float[]{0f, 0.35f, 0.72f, 1f}, Shader.TileMode.CLAMP);
        int outlineCol = isW ? 0xFF26150B : 0xFF070302;
        int outerRimCol = isW ? 0x48000000 : 0xEBEAE0D4; // Crisp ivory rim so dark pieces pop on dark walnut squares
        int accentCol = isW ? 0xFF3A2212 : 0xFFEFE4D4;
        int veinCol = isW ? 0x26A8885C : 0x457C4A2E;

        Path body = new Path(), base = new Path(), extra = new Path();
        RectF r = new RectF();

        if (type == 1) { // PAWN: chunky rounded base, domed skirt, plump spherical head
            r.set(-u * 0.70f, u * 0.56f, u * 0.70f, u * 0.84f); base.addRoundRect(r, u * 0.14f, u * 0.14f, Path.Direction.CW);
            body.moveTo(-u * 0.52f, u * 0.52f); body.cubicTo(-u * 0.54f, u * 0.18f, -u * 0.32f, -u * 0.04f, -u * 0.18f, -u * 0.08f);
            body.lineTo(u * 0.18f, -u * 0.08f); body.cubicTo(u * 0.32f, -u * 0.04f, u * 0.54f, u * 0.18f, u * 0.52f, u * 0.52f); body.close();
            extra.addCircle(0f, -u * 0.34f, u * 0.31f, Path.Direction.CW);
        } else if (type == 4) { // ROOK: sturdy pill base, tapered stone tower, wide 3-battlement parapet
            r.set(-u * 0.72f, u * 0.56f, u * 0.72f, u * 0.84f); base.addRoundRect(r, u * 0.14f, u * 0.14f, Path.Direction.CW);
            body.moveTo(-u * 0.56f, u * 0.52f); body.lineTo(-u * 0.44f, -u * 0.24f); body.lineTo(-u * 0.62f, -u * 0.36f);
            body.lineTo(-u * 0.62f, -u * 0.78f); body.lineTo(-u * 0.30f, -u * 0.78f); body.lineTo(-u * 0.30f, -u * 0.56f);
            body.lineTo(-u * 0.15f, -u * 0.56f); body.lineTo(-u * 0.15f, -u * 0.78f); body.lineTo(u * 0.15f, -u * 0.78f);
            body.lineTo(u * 0.15f, -u * 0.56f); body.lineTo(u * 0.30f, -u * 0.56f); body.lineTo(u * 0.30f, -u * 0.78f);
            body.lineTo(u * 0.62f, -u * 0.78f); body.lineTo(u * 0.62f, -u * 0.36f); body.lineTo(u * 0.44f, -u * 0.24f);
            body.lineTo(u * 0.56f, u * 0.52f); body.close();
        } else if (type == 2) { // KNIGHT: bold left-facing carved horse head with curved mane & pill base
            r.set(-u * 0.72f, u * 0.56f, u * 0.72f, u * 0.84f); base.addRoundRect(r, u * 0.14f, u * 0.14f, Path.Direction.CW);
            body.moveTo(-u * 0.52f, u * 0.52f); body.cubicTo(-u * 0.48f, u * 0.24f, -u * 0.22f, u * 0.08f, -u * 0.06f, -u * 0.06f);
            body.quadTo(-u * 0.24f, -u * 0.04f, -u * 0.38f, u * 0.06f); body.cubicTo(-u * 0.58f, u * 0.12f, -u * 0.72f, -u * 0.04f, -u * 0.66f, -u * 0.22f);
            body.cubicTo(-u * 0.56f, -u * 0.42f, -u * 0.34f, -u * 0.62f, -u * 0.16f, -u * 0.70f);
            body.lineTo(-u * 0.12f, -u * 0.88f); body.lineTo(u * 0.06f, -u * 0.72f);
            body.cubicTo(u * 0.48f, -u * 0.62f, u * 0.70f, -u * 0.14f, u * 0.60f, u * 0.52f); body.close();
        } else if (type == 3) { // BISHOP: signature twin scalloped scroll base, ovoid mitre, centered cross, top orb
            base.moveTo(-u * 0.84f, u * 0.76f); base.cubicTo(-u * 0.74f, u * 0.52f, -u * 0.34f, u * 0.48f, 0f, u * 0.64f);
            base.cubicTo(u * 0.34f, u * 0.48f, u * 0.74f, u * 0.52f, u * 0.84f, u * 0.76f);
            base.cubicTo(u * 0.60f, u * 0.86f, u * 0.24f, u * 0.84f, 0f, u * 0.74f);
            base.cubicTo(-u * 0.24f, u * 0.84f, -u * 0.60f, u * 0.86f, -u * 0.84f, u * 0.76f); base.close();
            body.moveTo(-u * 0.42f, u * 0.46f); body.cubicTo(-u * 0.64f, u * 0.14f, -u * 0.48f, -u * 0.44f, 0f, -u * 0.64f);
            body.cubicTo(u * 0.48f, -u * 0.44f, u * 0.64f, u * 0.14f, u * 0.42f, u * 0.46f); body.close();
            extra.addCircle(0f, -u * 0.75f, u * 0.14f, Path.Direction.CW);
        } else if (type == 5) { // QUEEN: pill base, 5-point flared royal coronet, 5 tip pearls
            r.set(-u * 0.70f, u * 0.56f, u * 0.70f, u * 0.84f); base.addRoundRect(r, u * 0.14f, u * 0.14f, Path.Direction.CW);
            body.moveTo(-u * 0.52f, u * 0.52f); body.lineTo(-u * 0.78f, -u * 0.42f); body.lineTo(-u * 0.38f, u * 0.04f);
            body.lineTo(-u * 0.38f, -u * 0.62f); body.lineTo(-u * 0.12f, -u * 0.04f); body.lineTo(0f, -u * 0.68f);
            body.lineTo(u * 0.12f, -u * 0.04f); body.lineTo(u * 0.38f, -u * 0.62f); body.lineTo(u * 0.38f, u * 0.04f);
            body.lineTo(u * 0.78f, -u * 0.42f); body.lineTo(u * 0.52f, u * 0.52f); body.close();
            float[][] pearls = {{-0.80f,-0.48f},{-0.39f,-0.68f},{0f,-0.75f},{0.39f,-0.68f},{0.80f,-0.48f}};
            for (float[] pt : pearls) extra.addCircle(pt[0] * u, pt[1] * u, u * 0.105f, Path.Direction.CW);
        } else { // KING: pill base, broad twin-lobed imperial crown, bold upright top cross
            r.set(-u * 0.70f, u * 0.56f, u * 0.70f, u * 0.84f); base.addRoundRect(r, u * 0.14f, u * 0.14f, Path.Direction.CW);
            body.moveTo(-u * 0.52f, u * 0.52f); body.cubicTo(-u * 0.90f, u * 0.04f, -u * 0.88f, -u * 0.60f, -u * 0.36f, -u * 0.54f);
            body.cubicTo(-u * 0.14f, -u * 0.50f, -u * 0.06f, -u * 0.32f, 0f, -u * 0.28f);
            body.cubicTo(u * 0.06f, -u * 0.32f, u * 0.14f, -u * 0.50f, u * 0.36f, -u * 0.54f);
            body.cubicTo(u * 0.88f, -u * 0.60f, u * 0.90f, u * 0.04f, u * 0.52f, u * 0.52f); body.close();
            extra.moveTo(-u * 0.10f, -u * 0.34f); extra.lineTo(-u * 0.10f, -u * 0.58f); extra.lineTo(-u * 0.28f, -u * 0.58f);
            extra.lineTo(-u * 0.28f, -u * 0.76f); extra.lineTo(-u * 0.10f, -u * 0.76f); extra.lineTo(-u * 0.10f, -u * 0.94f);
            extra.lineTo(u * 0.10f, -u * 0.94f); extra.lineTo(u * 0.10f, -u * 0.76f); extra.lineTo(u * 0.28f, -u * 0.76f);
            extra.lineTo(u * 0.28f, -u * 0.58f); extra.lineTo(u * 0.10f, -u * 0.58f); extra.lineTo(u * 0.10f, -u * 0.34f); extra.close();
        }

        c.save(); c.translate(cx, cy);

        // Pass 1: High-contrast outer halo rim (guarantees sharp visibility on both light & dark wood squares)
        halo.setColor(outerRimCol); halo.setStrokeWidth(sw * (isW ? 1.85f : 2.35f));
        c.drawPath(base, halo); c.drawPath(body, halo); if (!extra.isEmpty()) c.drawPath(extra, halo);

        // Pass 2: Marble-shaded fill + organic marble veining clipped cleanly inside silhouette
        fill.setShader(bodyGrad);
        c.drawPath(base, fill); c.drawPath(body, fill); if (!extra.isEmpty()) c.drawPath(extra, fill);
        fill.setShader(null);

        c.save();
        Path clipAll = new Path(body); clipAll.addPath(base); if (!extra.isEmpty()) clipAll.addPath(extra);
        c.clipPath(clipAll);
        stroke.setColor(veinCol); stroke.setStrokeWidth(Math.max(1f, size * 0.024f));
        Path vein = new Path();
        vein.moveTo(-u * 0.75f, u * 0.12f); vein.cubicTo(-u * 0.2f, -u * 0.25f, u * 0.25f, u * 0.30f, u * 0.75f, -u * 0.08f); c.drawPath(vein, stroke);
        vein.reset(); vein.moveTo(-u * 0.55f, u * 0.68f); vein.quadTo(0f, u * 0.42f, u * 0.65f, u * 0.74f); c.drawPath(vein, stroke);
        // Glossy top-left sheen highlight band
        fill.setColor(isW ? 0x44FFFFFF : 0x1EFFFFFF); c.drawOval(new RectF(-u * 0.55f, -u * 0.72f, u * 0.25f, -u * 0.05f), fill);
        c.restore();

        // Pass 3: Crisp dark silhouette contour strokes
        stroke.setColor(outlineCol); stroke.setStrokeWidth(sw);
        c.drawPath(base, stroke); c.drawPath(body, stroke); if (!extra.isEmpty()) c.drawPath(extra, stroke);

        // Pass 4: Signature sculpted interior details matching reference piece set
        stroke.setColor(accentCol); stroke.setStrokeWidth(sw * 0.82f);
        if (type == 1) { // Pawn collar ring & head highlight
            c.drawLine(-u * 0.34f, u * 0.26f, u * 0.34f, u * 0.26f, stroke);
        } else if (type == 4) { // Rook turret collar grooves
            c.drawLine(-u * 0.44f, -u * 0.28f, u * 0.44f, -u * 0.28f, stroke);
            c.drawLine(-u * 0.48f, u * 0.36f, u * 0.48f, u * 0.36f, stroke);
        } else if (type == 2) { // Knight arched mane curves, eye & nostril
            Path mane = new Path(); mane.moveTo(u * 0.14f, -u * 0.56f); mane.cubicTo(u * 0.44f, -u * 0.36f, u * 0.52f, u * 0.06f, u * 0.42f, u * 0.42f);
            c.drawPath(mane, stroke);
            mane.reset(); mane.moveTo(u * 0.04f, -u * 0.40f); mane.cubicTo(u * 0.26f, -u * 0.22f, u * 0.30f, u * 0.10f, u * 0.20f, u * 0.40f);
            c.drawPath(mane, stroke);
            fill.setColor(accentCol); c.drawCircle(-u * 0.22f, -u * 0.42f, u * 0.065f, fill);
            c.drawCircle(-u * 0.52f, -u * 0.10f, u * 0.042f, fill);
        } else if (type == 3) { // Bishop bold centered cross emblem & base collar
            stroke.setStrokeWidth(sw * 1.35f);
            c.drawLine(0f, -u * 0.28f, 0f, u * 0.16f, stroke); c.drawLine(-u * 0.20f, -u * 0.06f, u * 0.20f, -u * 0.06f, stroke);
            stroke.setStrokeWidth(sw * 0.80f); c.drawLine(-u * 0.36f, u * 0.34f, u * 0.36f, u * 0.34f, stroke);
        } else if (type == 5) { // Queen curved coronet base band
            Path band = new Path(); band.moveTo(-u * 0.46f, u * 0.36f); band.quadTo(0f, u * 0.24f, u * 0.46f, u * 0.36f); c.drawPath(band, stroke);
        } else { // King curved crown lobes & center rib
            Path band = new Path(); band.moveTo(-u * 0.46f, u * 0.36f); band.quadTo(0f, u * 0.22f, u * 0.46f, u * 0.36f); c.drawPath(band, stroke);
            c.drawLine(0f, -u * 0.22f, 0f, u * 0.28f, stroke);
        }
        c.restore();
    }

    // ==================== MAIN GAME RENDERING ====================

    public void draw(Canvas c, float viewW, float viewH) {
        // Grounded ambient drop shadow beneath the wooden board
        paint.setColor(0x66000000);
        tmpRect.set(boardRect.left + 4f * dp, boardRect.top + 8f * dp, boardRect.right + 5f * dp, boardRect.bottom + 11f * dp);
        c.drawRect(tmpRect, paint);

        Bitmap bc = boardCache;
        if (bc != null && !bc.isRecycled()) { srcRect.set(0, 0, bc.getWidth(), bc.getHeight()); c.drawBitmap(bc, srcRect, boardRect, bmpPaint); }

        float frame = boardRect.width() * FRAME_FRAC, inL = boardRect.left + frame, inT = boardRect.top + frame;
        float inSz = boardRect.width() - frame * 2f, sq = inSz / 8f;
        if (sq <= 0f) return;

        // 1. Last move clean luminous border & Selected square highlight
        if (inBounds(lastFR, lastFC)) {
            drawSquareOutline(c, inL + lastFC * sq, inT + lastFR * sq, sq, 0x308B7CF6, 0xCC9FA8FF, 2.4f * dp);
            drawSquareOutline(c, inL + lastTC * sq, inT + lastTR * sq, sq, 0x308B7CF6, 0xCC9FA8FF, 2.4f * dp);
        }
        if (inBounds(selR, selC)) drawSquareOutline(c, inL + selC * sq, inT + selR * sq, sq, 0x4822C55E, 0xEE4ADE80, 2.8f * dp);

        // 2. Pulsing Crimson King-in-Check radial glow
        boolean wChk = isKingInCheck(board, true), bChk = isKingInCheck(board, false);
        if (wChk || bChk) {
            int kingCode = wChk ? 6 : -6;
            for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++) if (board[r][col] == kingCode) {
                float cx = inL + col * sq + sq * 0.5f, cy = inT + r * sq + sq * 0.5f;
                int alpha = (int) (175 + Math.sin(checkPulse) * 45);
                paint.setShader(new RadialGradient(cx, cy, sq * 0.56f, (alpha << 24) | 0x00FF1E38, 0x00FF1E38, Shader.TileMode.CLAMP));
                c.drawRect(inL + col * sq, inT + r * sq, inL + (col + 1) * sq, inT + (r + 1) * sq, paint); paint.setShader(null);
            }
        }

        // 3. Stationary marble Staunton pieces
        for (int r = 0; r < 8; r++) for (int col = 0; col < 8; col++) {
            int p = board[r][col];
            if (p == 0 || (animProgress < 1f && r == animTR && col == animTC)) continue;
            drawCachedPieceOnSquare(c, p, inL + col * sq + sq * 0.5f, inT + r * sq + sq * 0.5f, sq, 0f);
        }

        // 4. Crisp luminous green legal move dots & capture rings (matches reference UI clarity)
        for (int i = 0; i < selectedMoves.size(); i++) {
            Move m = selectedMoves.get(i);
            float mx = inL + m.tc * sq + sq * 0.5f, my = inT + m.tr * sq + sq * 0.5f;
            if (board[m.tr][m.tc] != 0 || m.isEnPassant) {
                strokePaint.setColor(0x66FFF4D6); strokePaint.setStrokeWidth(5.2f * dp); c.drawCircle(mx, my, sq * 0.42f, strokePaint);
                strokePaint.setColor(0xEE18C935); strokePaint.setStrokeWidth(3.0f * dp); c.drawCircle(mx, my, sq * 0.42f, strokePaint);
            } else {
                paint.setColor(0x66F5E8C8); c.drawCircle(mx, my, sq * 0.24f, paint);
                paint.setColor(0xEE11B82A); c.drawCircle(mx, my, sq * 0.185f, paint);
            }
        }

        // 5. Smooth lifted sliding animation
        if (animProgress < 1f && animPiece != 0) {
            float ease = 1f - (1f - animProgress) * (1f - animProgress) * (1f - animProgress), lift = (float) Math.sin(animProgress * Math.PI);
            float ax = inL + (animFC + (animTC - animFC) * ease) * sq + sq * 0.5f, ay = inT + (animFR + (animTR - animFR) * ease) * sq + sq * 0.5f;
            drawCachedPieceOnSquare(c, animPiece, ax, ay, sq, lift);
        }

        // 6. Captured pieces & material advantage tray (portrait mode)
        if (viewH > viewW) {
            int adv = computeMaterialAdvantage();
            drawCapturedTray(c, capturedByWhite, boardRect.left, boardRect.bottom + 14f * dp, true, adv > 0 ? adv : 0);
            drawCapturedTray(c, capturedByBlack, boardRect.left, boardRect.bottom + 46f * dp, false, adv < 0 ? -adv : 0);
        }
    }

    private void drawSquareOutline(Canvas c, float sx, float sy, float sq, int fillCol, int borderCol, float bw) {
        paint.setColor(fillCol); c.drawRect(sx, sy, sx + sq, sy + sq, paint);
        strokePaint.setColor(borderCol); strokePaint.setStrokeWidth(bw);
        float ins = bw * 0.5f; c.drawRect(sx + ins, sy + ins, sx + sq - ins, sy + sq - ins, strokePaint);
    }

    private void drawCachedPieceOnSquare(Canvas c, int code, float cx, float cy, float sq, float lift) {
        float shX = sq * (0.04f + lift * 0.10f), shY = sq * (0.33f + lift * 0.09f);
        paint.setColor(lift > 0.01f ? 0x40000000 : 0x54000000);
        tmpRect.set(cx - sq * 0.35f + shX, cy + shY - sq * 0.10f, cx + sq * 0.37f + shX, cy + shY + sq * 0.12f);
        c.drawOval(tmpRect, paint);

        Bitmap bmp = pieceCache[code + 6];
        if (bmp != null && !bmp.isRecycled()) {
            float drawSz = sq * (1.06f + lift * 0.11f), liftY = lift * sq * 0.15f;
            tmpRect.set(cx - drawSz * 0.5f, cy - drawSz * 0.50f - liftY, cx + drawSz * 0.5f, cy + drawSz * 0.50f - liftY);
            srcRect.set(0, 0, bmp.getWidth(), bmp.getHeight()); c.drawBitmap(bmp, srcRect, tmpRect, bmpPaint);
        }
    }

    private int computeMaterialAdvantage() {
        final int[] v = {0, 1, 3, 3, 5, 9, 0}; int sum = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) { int p = board[r][c]; if (p != 0) sum += p > 0 ? v[p] : -v[-p]; }
        return sum;
    }

    private void drawCapturedTray(Canvas c, List<Integer> caps, float x, float y, boolean whiteCap, int advantage) {
        textPaint.setTextAlign(Paint.Align.LEFT); textPaint.setColor(colTextSecondary); textPaint.setTextSize(12f * dp);
        c.drawText((whiteCap ? "White" : "Black") + (advantage > 0 ? (" +" + advantage) : "") + ":", x, y + 16f * dp, textPaint);
        float startX = x + 76f * dp, pSz = 24f * dp, step = Math.min(18f * dp, Math.max(10f * dp, (boardRect.width() - 84f * dp) / Math.max(1, caps.size())));
        for (int i = 0; i < caps.size(); i++) {
            Bitmap bmp = pieceCache[(whiteCap ? -caps.get(i) : caps.get(i)) + 6];
            if (bmp != null && !bmp.isRecycled()) {
                float px = startX + i * step; tmpRect.set(px, y, px + pSz, y + pSz);
                srcRect.set(0, 0, bmp.getWidth(), bmp.getHeight()); c.drawBitmap(bmp, srcRect, tmpRect, bmpPaint);
            }
        }
    }

    public void drawPromotionModal(Canvas c, float viewW, float viewH) {
        paint.setColor(colDimScrim); c.drawRect(0f, 0f, viewW, viewH, paint);
        tmpRect.set(promoButtons[0].left - 16f * dp, promoButtons[0].top - 44f * dp, promoButtons[3].right + 16f * dp, promoButtons[0].bottom + 16f * dp);
        paint.setColor(colCard); c.drawRoundRect(tmpRect, 22f * dp, 22f * dp, paint);
        strokePaint.setColor(colCardBorder); strokePaint.setStrokeWidth(1.5f * dp); c.drawRoundRect(tmpRect, 22f * dp, 22f * dp, strokePaint);
        textPaint.setTextAlign(Paint.Align.CENTER); textPaint.setColor(colTextPrimary); textPaint.setTextSize(16f * dp);
        c.drawText("Promote Pawn", tmpRect.centerX(), tmpRect.top + 28f * dp, textPaint);

        int[] choices = {5, 4, 3, 2}; int sign = whiteTurn ? 1 : -1;
        for (int i = 0; i < 4; i++) {
            paint.setColor(colPillTile); c.drawRoundRect(promoButtons[i], 14f * dp, 14f * dp, paint);
            int code = choices[i] * sign; Bitmap bmp = pieceCache[code + 6];
            if (bmp != null && !bmp.isRecycled()) {
                float ins = promoButtons[i].width() * 0.08f;
                tmpRect.set(promoButtons[i].left + ins, promoButtons[i].top + ins, promoButtons[i].right - ins, promoButtons[i].bottom - ins);
                srcRect.set(0, 0, bmp.getWidth(), bmp.getHeight()); c.drawBitmap(bmp, srcRect, tmpRect, bmpPaint);
            } else drawMarbleStauntonPiece(c, code, promoButtons[i].centerX(), promoButtons[i].centerY(), promoButtons[i].width() * 0.78f);
        }
    }

    /** Renders a miniature sunlit walnut/maple wooden board & marble pieces for the Hub card. */
    public static void drawMiniPreview(Canvas c, RectF r, float dp) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), s = new Paint(Paint.ANTI_ALIAS_FLAG); s.setStyle(Paint.Style.STROKE);
        Path clip = new Path(); clip.addRoundRect(r, 14f * dp, 14f * dp, Path.Direction.CW);
        c.save(); c.clipPath(clip);
        float sq = r.width() / 4f;
        for (int row = 0; row < 4; row++) for (int col = 0; col < 4; col++) {
            float sx = r.left + col * sq, sy = r.top + row * sq; boolean light = (row + col) % 2 == 0;
            p.setShader(new LinearGradient(sx, sy, sx + sq, sy + sq, light ? 0xFFF7E8C9 : 0xFF422214, light ? 0xFFE0C59B : 0xFF26120A, Shader.TileMode.CLAMP));
            c.drawRect(sx, sy, sx + sq, sy + sq, p);
        }
        p.setShader(null);
        drawMarbleStauntonPiece(c, 6, r.left + sq * 1.5f, r.top + sq * 2.5f, sq * 0.88f);
        drawMarbleStauntonPiece(c, -5, r.left + sq * 2.5f, r.top + sq * 1.5f, sq * 0.88f);
        c.restore();
        s.setColor(0xFF7D3D1A); s.setStrokeWidth(3.4f * dp); c.drawRoundRect(r, 14f * dp, 14f * dp, s);
        s.setColor(0xFFF2E0BE); s.setStrokeWidth(1.1f * dp);
        c.drawRoundRect(new RectF(r.left + 2.3f * dp, r.top + 2.3f * dp, r.right - 2.3f * dp, r.bottom - 2.3f * dp), 12f * dp, 12f * dp, s);
    }
}