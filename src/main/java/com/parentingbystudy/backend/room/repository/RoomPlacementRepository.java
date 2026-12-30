package com.parentingbystudy.backend.room.repository;

import com.parentingbystudy.backend.room.entity.RoomSlot;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.EnumMap;
import java.util.Map;

@Repository
@RequiredArgsConstructor
public class RoomPlacementRepository {

    private final JdbcClient jdbcClient;

    public Map<RoomSlot, Integer> findByMemberId(long memberId) {
        return jdbcClient.sql("""
                        SELECT spot_code, item_id
                        FROM tbl_room_placement
                        WHERE member_id = :memberId
                        """)
                .param("memberId", memberId)
                .query(rows -> {
                    Map<RoomSlot, Integer> placements = new EnumMap<>(RoomSlot.class);
                    while (rows.next()) {
                        placements.put(RoomSlot.valueOf(rows.getString("spot_code")), rows.getInt("item_id"));
                    }
                    return placements;
                });
    }
}
