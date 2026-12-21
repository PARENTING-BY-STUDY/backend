package com.parentingbystudy.backend.festival.play.service;

import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

// MVP 스피드 빙고는 3×3 용어판(part_no 1~9)을 사용한다. (FES-002)
@Component
public class SpeedBingoBoardCalculator {

    public static final int BOARD_SIZE = 3;
    public static final int REQUIRED_CELL_COUNT = 9;
    public static final int REQUIRED_QUESTION_COUNT = 9;

    private static final List<int[]> WINNING_LINES = List.of(
            new int[]{1, 2, 3},
            new int[]{4, 5, 6},
            new int[]{7, 8, 9},
            new int[]{1, 4, 7},
            new int[]{2, 5, 8},
            new int[]{3, 6, 9},
            new int[]{1, 5, 9},
            new int[]{3, 5, 7}
    );

    public int countCompletedLines(Set<Integer> markedPartNumbers) {
        if (markedPartNumbers == null || markedPartNumbers.size() < BOARD_SIZE) {
            return 0;
        }
        int lines = 0;
        for (int[] line : WINNING_LINES) {
            if (markedPartNumbers.contains(line[0])
                    && markedPartNumbers.contains(line[1])
                    && markedPartNumbers.contains(line[2])) {
                lines++;
            }
        }
        return lines;
    }
}
