package com.parentingbystudy.backend.learning.content.service;

import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 문답 칸의 글 한 줄을 카드 앞면(term)과 뒷면(meaning)으로 나눈 결과.
 * AI 서버는 문답을 "질문 → 답" 형태로 저장한다. (AI-API-003)
 */
record FlashcardText(String term, String meaning) {

    private static final String ARROW = "(?:→|->)";

    // 모든 규칙에서 term은 앞면(질문), meaning은 뒷면(답)으로 잡은 부분이다.
    // 위에서부터 차례로 맞춰 보고, 처음 맞는 규칙 하나만 쓴다.

    // 1순위: "Q: 질문 A: 답"에서 A 표시의 위치가 확실한 경우. A 앞이 화살표, 줄바꿈, 물음표 중 하나다.
    // 질문이나 답 안에도 화살표가 있을 수 있어("Q: A → B / A: C") 화살표 규칙보다 먼저 본다.
    // A 바로 앞의 화살표는 구분 기호이므로 앞면에 남기지 않는다. ("Q: 질문 → A: 답")
    // 답이 비어 있어도 여기서 맞춰야 아래 화살표 규칙이 질문을 잘못 자르지 않는다. (빈 답은 parse에서 건너뛴다)
    private static final Pattern CLEAR_LABEL = Pattern.compile(
            "^Q\\s*[:.](?<term>.+?)(?:\\s*" + ARROW + "\\s*|\\s*\\R\\s*|(?<=[?？])\\s+)A\\s*[:.](?<meaning>.*)$",
            Pattern.DOTALL);
    // 2순위: 물음표 바로 뒤의 화살표. 질문 안에 화살표가 있어도("A → B는 무엇인가? → 답") 바르게 나눈다.
    private static final Pattern AFTER_QUESTION_MARK =
            Pattern.compile("^(?<term>.+?[?？])\\s*" + ARROW + "(?<meaning>.+)$", Pattern.DOTALL);
    // 3순위: A 앞이 빈칸뿐인 "Q: 질문 A: 답". "비타민 A."의 A를 답 표시로 착각하지 않도록
    // Q 뒤에 쓴 기호(: 또는 .)와 A 뒤의 기호가 같을 때만 답 표시로 본다.
    private static final Pattern INLINE_LABEL = Pattern.compile(
            "^Q\\s*(?<mark>[:.])(?<term>.+?)\\sA\\s*\\k<mark>(?<meaning>.*)$", Pattern.DOTALL);
    // 4순위: 처음 나오는 화살표. ("광합성 장소 → 엽록체")
    private static final Pattern FIRST_ARROW =
            Pattern.compile("^(?<term>.+?)" + ARROW + "(?<meaning>.+)$", Pattern.DOTALL);
    // 5순위: 첫 줄에 질문, 다음 줄에 답을 쓴 경우
    private static final Pattern FIRST_LINE =
            Pattern.compile("^(?<term>[^\\r\\n]+)\\R(?<meaning>.+)$", Pattern.DOTALL);

    // 위에 적은 순위 그대로다. 순서를 바꾸면 질문이 잘릴 수 있다.
    private static final List<Pattern> RULES =
            List.of(CLEAR_LABEL, AFTER_QUESTION_MARK, INLINE_LABEL, FIRST_ARROW, FIRST_LINE);

    /** 나눌 수 없거나 한쪽이 비면 내용을 지어내지 않고 빈 값을 돌려준다. */
    static Optional<FlashcardText> parse(String content) {
        String text = content.strip();
        for (Pattern pattern : RULES) {
            Matcher matcher = pattern.matcher(text);
            if (matcher.matches()) {
                // "Q:", "A:" 표시는 카드에 보일 필요가 없어 지운다.
                String term = matcher.group("term").strip().replaceFirst("^Q\\s*[:.]", "").strip();
                String meaning = matcher.group("meaning").strip().replaceFirst("^A\\s*[:.]", "").strip();
                // 빈 앞면·뒷면은 DB 제약(ck_38_1)에도 걸리므로 저장하기 전에 거른다.
                return term.isEmpty() || meaning.isEmpty()
                        ? Optional.empty() : Optional.of(new FlashcardText(term, meaning));
            }
        }
        return Optional.empty();
    }
}
