package com.example.demo.member.repository;

import java.util.Optional;

import com.example.demo.common.repository.DAO;
import com.example.demo.member.models.Member;

public interface MemberRepository extends DAO<Member, Integer> {

    Optional<Member> findByAccount(String account);

    Optional<Member> findByEmail(String email);

    Optional<Member> findByPhone(String phone);
}
