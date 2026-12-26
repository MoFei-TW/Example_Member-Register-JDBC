package com.example.demo.member.dto;

import com.example.demo.member.models.Member;

public class RegisterRequest {

    private String account;

    private String password;

    private String username;

    private String email;

    private String phone;

    public String getAccount() {
        return account;
    }

    public void setAccount(String account) {
        this.account = account;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public Member toMember() {
        Member member = new Member();
        member.setAccount(this.account);
        member.setPassword(this.password);
        member.setUsername(this.username);
        member.setEmail(this.email);
        member.setPhone(this.phone);
        return member;
    }
}
