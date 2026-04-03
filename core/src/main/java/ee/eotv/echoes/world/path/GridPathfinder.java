package ee.eotv.echoes.world.path;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.PriorityQueue;

public class GridPathfinder {
    private static final float CELL_SIZE = 0.5f;
    private static final float SEARCH_MARGIN = 1.5f;
    private static final float LOCAL_SEARCH_PADDING = 8f;
    private static final int[][] NEIGHBOR_OFFSETS = {
        {1, 0}, {-1, 0}, {0, 1}, {0, -1},
        {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    public Array<Vector2> findPath(Vector2 start,
                                   Vector2 target,
                                   Array<Rectangle> obstacles,
                                   Rectangle navigationBounds,
                                   float clearance) {
        Array<Vector2> localPath = findPathWithinBounds(start, target, obstacles, createSearchBounds(start, target, navigationBounds), clearance);
        if (localPath.size > 0) {
            return localPath;
        }

        if (navigationBounds != null && navigationBounds.width > 0f && navigationBounds.height > 0f) {
            Rectangle fullBounds = new Rectangle(
                navigationBounds.x - SEARCH_MARGIN,
                navigationBounds.y - SEARCH_MARGIN,
                navigationBounds.width + SEARCH_MARGIN * 2f,
                navigationBounds.height + SEARCH_MARGIN * 2f
            );
            return findPathWithinBounds(start, target, obstacles, fullBounds, clearance);
        }

        return localPath;
    }

    private Array<Vector2> findPathWithinBounds(Vector2 start,
                                                Vector2 target,
                                                Array<Rectangle> obstacles,
                                                Rectangle bounds,
                                                float clearance) {
        Array<Vector2> result = new Array<>();
        if (!isFinite(start) || !isFinite(target)) {
            return result;
        }

        int gridWidth = Math.max(3, MathUtils.ceil(bounds.width / CELL_SIZE));
        int gridHeight = Math.max(3, MathUtils.ceil(bounds.height / CELL_SIZE));
        boolean[][] blocked = buildBlockedGrid(bounds, gridWidth, gridHeight, obstacles, clearance);

        GridCell startCell = findNearestOpenCell(toGridX(start.x, bounds), toGridY(start.y, bounds), blocked);
        GridCell targetCell = findNearestOpenCell(toGridX(target.x, bounds), toGridY(target.y, bounds), blocked);
        if (startCell == null || targetCell == null) {
            return result;
        }
        Vector2 targetAnchor = toWorld(targetCell, bounds);
        if (startCell.x == targetCell.x && startCell.y == targetCell.y) {
            result.add(canReachTargetExactly(start, target, obstacles, clearance) ? new Vector2(target) : targetAnchor);
            return result;
        }

        GridCell[] parents = runAStar(startCell, targetCell, blocked);
        if (parents == null) {
            return result;
        }

        Array<Vector2> rawPath = rebuildWorldPath(startCell, targetCell, parents, bounds, gridHeight);
        if (rawPath.size == 0) {
            return result;
        }
        return smoothPath(start, target, targetAnchor, rawPath, obstacles, clearance);
    }

    private Rectangle createSearchBounds(Vector2 start, Vector2 target, Rectangle navigationBounds) {
        float minX = Math.min(start.x, target.x) - LOCAL_SEARCH_PADDING;
        float minY = Math.min(start.y, target.y) - LOCAL_SEARCH_PADDING;
        float maxX = Math.max(start.x, target.x) + LOCAL_SEARCH_PADDING;
        float maxY = Math.max(start.y, target.y) + LOCAL_SEARCH_PADDING;

        if (navigationBounds != null && navigationBounds.width > 0f && navigationBounds.height > 0f) {
            float navMinX = navigationBounds.x - SEARCH_MARGIN;
            float navMinY = navigationBounds.y - SEARCH_MARGIN;
            float navMaxX = navigationBounds.x + navigationBounds.width + SEARCH_MARGIN;
            float navMaxY = navigationBounds.y + navigationBounds.height + SEARCH_MARGIN;
            minX = Math.max(minX, navMinX);
            minY = Math.max(minY, navMinY);
            maxX = Math.min(maxX, navMaxX);
            maxY = Math.min(maxY, navMaxY);
        }

        Rectangle bounds = new Rectangle(minX, minY, Math.max(CELL_SIZE * 3f, maxX - minX), Math.max(CELL_SIZE * 3f, maxY - minY));
        expandBoundsToInclude(bounds, start);
        expandBoundsToInclude(bounds, target);
        return bounds;
    }

    private void expandBoundsToInclude(Rectangle bounds, Vector2 point) {
        float minX = Math.min(bounds.x, point.x - SEARCH_MARGIN);
        float minY = Math.min(bounds.y, point.y - SEARCH_MARGIN);
        float maxX = Math.max(bounds.x + bounds.width, point.x + SEARCH_MARGIN);
        float maxY = Math.max(bounds.y + bounds.height, point.y + SEARCH_MARGIN);
        bounds.set(minX, minY, maxX - minX, maxY - minY);
    }

    private boolean[][] buildBlockedGrid(Rectangle bounds,
                                         int gridWidth,
                                         int gridHeight,
                                         Array<Rectangle> obstacles,
                                         float clearance) {
        boolean[][] blocked = new boolean[gridWidth][gridHeight];
        for (int gx = 0; gx < gridWidth; gx++) {
            for (int gy = 0; gy < gridHeight; gy++) {
                float worldX = bounds.x + (gx + 0.5f) * CELL_SIZE;
                float worldY = bounds.y + (gy + 0.5f) * CELL_SIZE;
                blocked[gx][gy] = isBlocked(worldX, worldY, obstacles, clearance);
            }
        }
        return blocked;
    }

    private boolean isBlocked(float x, float y, Array<Rectangle> obstacles, float clearance) {
        for (Rectangle obstacle : obstacles) {
            float minX = obstacle.x - clearance;
            float minY = obstacle.y - clearance;
            float maxX = obstacle.x + obstacle.width + clearance;
            float maxY = obstacle.y + obstacle.height + clearance;
            if (x >= minX && x <= maxX && y >= minY && y <= maxY) {
                return true;
            }
        }
        return false;
    }

    private GridCell findNearestOpenCell(int startX, int startY, boolean[][] blocked) {
        int width = blocked.length;
        int height = blocked[0].length;
        if (isInside(startX, startY, width, height) && !blocked[startX][startY]) {
            return new GridCell(startX, startY);
        }

        boolean[][] visited = new boolean[width][height];
        ArrayDeque<GridCell> queue = new ArrayDeque<>();
        if (isInside(startX, startY, width, height)) {
            queue.add(new GridCell(startX, startY));
            visited[startX][startY] = true;
        }

        while (!queue.isEmpty()) {
            GridCell current = queue.removeFirst();
            for (int[] offset : NEIGHBOR_OFFSETS) {
                int nextX = current.x + offset[0];
                int nextY = current.y + offset[1];
                if (!isInside(nextX, nextY, width, height) || visited[nextX][nextY]) {
                    continue;
                }
                if (!blocked[nextX][nextY]) {
                    return new GridCell(nextX, nextY);
                }
                visited[nextX][nextY] = true;
                queue.addLast(new GridCell(nextX, nextY));
            }
        }
        return null;
    }

    private GridCell[] runAStar(GridCell start, GridCell target, boolean[][] blocked) {
        int width = blocked.length;
        int height = blocked[0].length;
        float[][] gScore = new float[width][height];
        boolean[][] closed = new boolean[width][height];
        GridCell[] parents = new GridCell[width * height];
        for (int gx = 0; gx < width; gx++) {
            for (int gy = 0; gy < height; gy++) {
                gScore[gx][gy] = Float.POSITIVE_INFINITY;
            }
        }

        PriorityQueue<PathNode> open = new PriorityQueue<>(Comparator.comparingDouble(node -> node.fScore));
        gScore[start.x][start.y] = 0f;
        open.add(new PathNode(start.x, start.y, heuristic(start, target)));

        while (!open.isEmpty()) {
            PathNode current = open.poll();
            if (closed[current.x][current.y]) {
                continue;
            }
            closed[current.x][current.y] = true;
            if (current.x == target.x && current.y == target.y) {
                return parents;
            }

            for (int[] offset : NEIGHBOR_OFFSETS) {
                int nextX = current.x + offset[0];
                int nextY = current.y + offset[1];
                if (!isInside(nextX, nextY, width, height) || blocked[nextX][nextY] || closed[nextX][nextY]) {
                    continue;
                }
                if (offset[0] != 0 && offset[1] != 0) {
                    if (blocked[current.x + offset[0]][current.y] || blocked[current.x][current.y + offset[1]]) {
                        continue;
                    }
                }

                float stepCost = (offset[0] != 0 && offset[1] != 0) ? 1.4142135f : 1f;
                float candidateG = gScore[current.x][current.y] + stepCost;
                if (candidateG >= gScore[nextX][nextY]) {
                    continue;
                }
                gScore[nextX][nextY] = candidateG;
                parents[toIndex(nextX, nextY, height)] = new GridCell(current.x, current.y);
                float fScore = candidateG + heuristic(nextX, nextY, target.x, target.y);
                open.add(new PathNode(nextX, nextY, fScore));
            }
        }
        return null;
    }

    private Array<Vector2> rebuildWorldPath(GridCell start, GridCell target, GridCell[] parents, Rectangle bounds, int gridHeight) {
        Array<Vector2> cells = new Array<>();
        GridCell cursor = target;
        while (cursor != null && !(cursor.x == start.x && cursor.y == start.y)) {
            cells.add(toWorld(cursor, bounds));
            cursor = parents[toIndex(cursor.x, cursor.y, gridHeight)];
        }
        cells.reverse();
        return cells;
    }

    private Array<Vector2> smoothPath(Vector2 start,
                                      Vector2 target,
                                      Vector2 targetAnchor,
                                      Array<Vector2> rawPath,
                                      Array<Rectangle> obstacles,
                                      float clearance) {
        Array<Vector2> smoothed = new Array<>();
        Vector2 anchor = new Vector2(start);
        int index = 0;

        while (index < rawPath.size) {
            int bestVisible = index;
            for (int candidate = rawPath.size - 1; candidate >= index; candidate--) {
                if (segmentClear(anchor, rawPath.get(candidate), obstacles, clearance)) {
                    bestVisible = candidate;
                    break;
                }
            }
            Vector2 waypoint = rawPath.get(bestVisible);
            smoothed.add(new Vector2(waypoint));
            anchor.set(waypoint);
            index = bestVisible + 1;
        }

        Vector2 finalTarget = canReachTargetExactly(anchor, target, obstacles, clearance)
            ? target
            : targetAnchor;
        if (smoothed.size == 0 || !smoothed.peek().epsilonEquals(finalTarget, 0.1f)) {
            smoothed.add(new Vector2(finalTarget));
        }
        return smoothed;
    }

    private boolean canReachTargetExactly(Vector2 from, Vector2 target, Array<Rectangle> obstacles, float clearance) {
        return !isBlocked(target.x, target.y, obstacles, clearance)
            && segmentClear(from, target, obstacles, clearance);
    }

    public boolean isSegmentClear(Vector2 from, Vector2 to, Array<Rectangle> obstacles, float clearance) {
        return segmentClear(from, to, obstacles, clearance);
    }

    private boolean segmentClear(Vector2 from, Vector2 to, Array<Rectangle> obstacles, float clearance) {
        float distance = from.dst(to);
        if (distance <= 0.001f) {
            return true;
        }
        int steps = Math.max(1, MathUtils.ceil(distance / (CELL_SIZE * 0.5f)));
        for (int i = 0; i <= steps; i++) {
            float alpha = i / (float) steps;
            float sampleX = MathUtils.lerp(from.x, to.x, alpha);
            float sampleY = MathUtils.lerp(from.y, to.y, alpha);
            if (isBlocked(sampleX, sampleY, obstacles, clearance)) {
                return false;
            }
        }
        return true;
    }

    private Vector2 toWorld(GridCell cell, Rectangle bounds) {
        return new Vector2(
            bounds.x + (cell.x + 0.5f) * CELL_SIZE,
            bounds.y + (cell.y + 0.5f) * CELL_SIZE
        );
    }

    private int toGridX(float worldX, Rectangle bounds) {
        return MathUtils.clamp((int) ((worldX - bounds.x) / CELL_SIZE), 0,
            Math.max(0, MathUtils.ceil(bounds.width / CELL_SIZE) - 1));
    }

    private int toGridY(float worldY, Rectangle bounds) {
        return MathUtils.clamp((int) ((worldY - bounds.y) / CELL_SIZE), 0,
            Math.max(0, MathUtils.ceil(bounds.height / CELL_SIZE) - 1));
    }

    private boolean isInside(int x, int y, int width, int height) {
        return x >= 0 && y >= 0 && x < width && y < height;
    }

    private int toIndex(int x, int y, int height) {
        return x * height + y;
    }

    private float heuristic(GridCell from, GridCell to) {
        return heuristic(from.x, from.y, to.x, to.y);
    }

    private float heuristic(int fromX, int fromY, int toX, int toY) {
        return Math.abs(toX - fromX) + Math.abs(toY - fromY);
    }

    private boolean isFinite(Vector2 point) {
        return point != null && Float.isFinite(point.x) && Float.isFinite(point.y);
    }

    private static final class PathNode {
        private final int x;
        private final int y;
        private final float fScore;

        private PathNode(int x, int y, float fScore) {
            this.x = x;
            this.y = y;
            this.fScore = fScore;
        }
    }

    private static final class GridCell {
        private final int x;
        private final int y;

        private GridCell(int x, int y) {
            this.x = x;
            this.y = y;
        }
    }
}
