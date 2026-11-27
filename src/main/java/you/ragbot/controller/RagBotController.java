package you.ragbot.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import static you.ragbot.config.Constants.*;

@Controller
public class RagBotController {
    @GetMapping(LOGIN_PAGE)
    public String loginPage(){
        return "login";
    }

    @GetMapping(USER_PAGE)
    public String userPage(){
        return "user";
    }

    @GetMapping(ADMIN_PAGE)
    public String adminPage(){
        return "admin";
    }
}