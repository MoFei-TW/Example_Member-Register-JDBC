package com.example.demo.index;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import com.example.demo.member.service.MemberService;

@Controller
public class IndexController {

    private final MemberService memberService;

    public IndexController(MemberService memberService) {
        this.memberService = memberService;
    }

    @RequestMapping(path = "/", method = RequestMethod.GET)
    public String index(Model model) {
        model.addAttribute("memberCount", memberService.count());
        return "index/index";
    }
}
