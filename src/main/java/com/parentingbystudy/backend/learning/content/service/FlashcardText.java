package com.parentingbystudy.backend.learning.content.service;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 문답 칸의 글 한 줄을 카드 앞면(term)과 뒷면(meaning)으로 나눈 결과.
 * AI 서버는 문답을 "질문 → 답" 형태로 저장한다. (AI-API-003)
 */
record FlashcardText(String term, String meaning) {

    private static final String ARROW = "(?:→|->)";

    // 1순위: 물음표 바로 뒤의 화살표. 질문 안에 화살표가 있어도("A → B는 무엇인가? → 답") 바르게 나눈다.
    private static final Pattern AFTER_QUESTION_MARK =
            Pattern.compile("^(.+?[?？])\\s*" + ARROW + "(.+)$", Pattern.DOTALL);
    // 2순위: 처음 나오는 화살표. ("광합성 장소 → 엽록체")
    private static final Pattern FIRST_ARROW = Pattern.compile("^(.+?)" + ARROW + "(.+)$", Pattern.DOTALL);
    // 3순위: 화살표 없이 "Q: 질문 A: 답"으로 쓴 경우
    private static final Pattern LABELED = Pattern.compile("^Q\\s*[:.](.+?)\\sA\\s*[:.](.+)$", Pattern.DOTALL);
    // 4순위: 첫 줄에 질문, 다음 줄에 답을 쓴 경우
    private static final Pattern FIRST_LINE = Pattern.compile("^([^\\r\\n]+)\\R(.+)$", Pattern.DOTALL);

    /** 나눌 수 없거나 한쪽이 비면 내용을 지어내지 않고 빈 값을 돌려준다. */
    static Optional<FlashcardText> parse(String content) {
        String text = content.strip();
        for (Pattern pattern : new Pattern[]{AFTER_QUESTION_MARK, FIRST_ARROW, LABELED, FIRST_LINE}) {
            Matcher matcher = pattern.matcher(text);
            if (matcher.matches()) {
                // "Q:", "A:" 표시는 카드에 보일 필요가 없어 지운다.
                String term = matcher.group(1).strip().replaceFirst("^Q\\s*[:.]", "").strip();
                String meaning = matcher.group(2).strip().replaceFirst("^A\\s*[:.]", "").strip();
                // 빈 앞면·뒷면은 DB 제약(ck_38_1)에도 걸리므로 저장하기 전에 거른다.
                return term.isEmpty() || meaning.isEmpty()
                        ? Optional.empty() : Optional.of(new FlashcardText(term, meaning));
            }
        }
        return Optional.empty();
    }
}
