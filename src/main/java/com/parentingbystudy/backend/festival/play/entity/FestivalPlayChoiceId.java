package com.parentingbystudy.backend.festival.play.entity;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class FestivalPlayChoiceId implements Serializable {

    private Long playId;
    private FestivalPlayChoiceRole choiceRole;
    private int choiceSlot;
}
