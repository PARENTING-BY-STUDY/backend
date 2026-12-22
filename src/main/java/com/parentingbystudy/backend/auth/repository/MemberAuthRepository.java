package com.parentingbystudy.backend.auth.repository;

import com.parentingbystudy.backend.auth.entity.MemberAuth;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MemberAuthRepository extends JpaRepository<MemberAuth, Long> {
}
