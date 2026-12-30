package com.parentingbystudy.backend.member.repository;

import com.parentingbystudy.backend.member.entity.Member;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;

public interface MemberRepository extends JpaRepository<Member, Long> {

    // DB 고유 제약으로 동시 가입을 판별하고 정상적인 중복 요청의 DB 예외를 피한다.
    @Modifying
    @Query(value = """
            INSERT INTO tbl_member (email, nickname, joined_at, terms_agreed_at, privacy_agreed_at,
                                    free_hint_next_reset_at)
            VALUES (:email, :nickname, :joinedAt, :joinedAt, :joinedAt, :freeHintNextResetAt)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertEmailMember(@Param("email") String email,
                          @Param("nickname") String nickname,
                          @Param("joinedAt") Instant joinedAt,
                          @Param("freeHintNextResetAt") Instant freeHintNextResetAt);

    Optional<Member> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query("SELECT COUNT(member) > 0 FROM Member member WHERE LOWER(member.email) = :email")
    boolean existsByNormalizedEmail(@Param("email") String email);

    boolean existsByNickname(String nickname);

    @Query("SELECT member.nickname FROM Member member WHERE member.nickname IN :nicknames")
    Set<String> findTakenNicknames(@Param("nicknames") Collection<String> nicknames);
}
