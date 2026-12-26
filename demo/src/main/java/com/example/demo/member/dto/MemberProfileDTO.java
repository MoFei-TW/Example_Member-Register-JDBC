package com.example.demo.member.dto;

import java.io.Serializable;

import com.example.demo.member.models.Member;

public record MemberProfileDTO(
        Integer id,
        String account,
        String username,
        String email,
        String phone
) implements Serializable {

    private static final long serialVersionUID = 1L;

    public static MemberProfileDTO from(Member member) {
        if (member == null) {
            return null;
        }
        return new MemberProfileDTO(
                member.getId(),
                member.getAccount(),
                member.getUsername(),
                member.getEmail(),
                member.getPhone()
        );
    }
}
