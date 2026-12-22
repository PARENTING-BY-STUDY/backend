package com.parentingbystudy.backend.auth.repository;

import com.parentingbystudy.backend.auth.entity.LoginProvider;
import com.parentingbystudy.backend.auth.entity.MemberAuth;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MemberAuthRepository extends JpaRepository<MemberAuth, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT auth FROM MemberAuth auth
            WHERE auth.memberId IN (SELECT member.memberId FROM Member member WHERE LOWER(member.email) = :email)
            AND auth.loginProvider = :provider
            """)
    List<MemberAuth> findForLogin(@Param("email") String email, @Param("provider") LoginProvider provider);
}
