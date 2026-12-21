package com.parentingbystudy.backend.festival.content.entity;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class FestivalSolutionId implements Serializable {

    private Long festivalQuestionId;
    private FestivalAnswerRole answerRole;
    private int answerSlot;
}
