package com.parentingbystudy.backend.festival.bracket.entity;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class FestivalMatchSideId implements Serializable {

    private Long matchId;
    private Long entrantId;
}
