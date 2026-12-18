package com.parentingbystudy.backend.festival.bracket.repository;

import com.parentingbystudy.backend.festival.bracket.entity.FestivalOpponent;
import java.util.List;

// ERD tbl_festival_opponent 조회 경계
public interface FestivalOpponentRepository {

    List<FestivalOpponent> findAll();
}
