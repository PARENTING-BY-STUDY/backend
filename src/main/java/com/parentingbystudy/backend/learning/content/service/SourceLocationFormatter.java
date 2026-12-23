package com.parentingbystudy.backend.learning.content.service;

// 카드·노트의 근거가 원문 어디에 있는지 화면용 글자로 바꾼다. 예: p.3, 7~9줄, 1장 · 2문단
// 정리 노트와 플래시카드가 같은 표기를 쓰도록 한 곳에 모았다.
public final class SourceLocationFormatter {

    // 객체를 만들 필요 없이 format()만 쓰는 클래스라 생성자를 막는다.
    private SourceLocationFormatter() {
    }

    // AI-API-003과 동일하게 PDF 쪽, 텍스트 줄, 제목·문단 순으로 표시한다.
    public static String format(Long locatorId, Integer page, Integer startLine, Integer endLine,
                                String heading, Integer paragraph) {
        // 쪽 번호가 있으면 PDF 자료이므로 쪽만 표시한다.
        if (page != null) {
            return "p." + page;
        }
        // 제목(title)과 위치(position)를 따로 만든 뒤 마지막에 합친다.
        String title = heading == null ? "" : heading.strip();
        String position = "";
        if (startLine != null) {
            // 시작 줄과 끝 줄이 같으면 "7줄", 다르면 "7~9줄"로 표시한다.
            String end = endLine == null || endLine.equals(startLine) ? "" : "~" + endLine;
            position = startLine + end + "줄";
        } else if (paragraph != null) {
            position = paragraph + "문단";
        }
        // 표시할 정보가 하나도 없으면 위치 번호라도 보여 준다.
        if (title.isEmpty() && position.isEmpty()) {
            return "원문 위치 " + locatorId;
        }
        if (title.isEmpty()) {
            return position;
        }
        return position.isEmpty() ? title : title + " · " + position;
    }
}
