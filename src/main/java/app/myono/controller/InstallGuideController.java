package app.myono.controller;

import java.util.Locale;

import app.myono.model.SignupPhone;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * «Guida per l'installazione dell'app mobile» (31/12), one page per phone. Public: the sign-up links it before there is an
 * account, and the invitation is read on a phone where nobody has signed in.
 */
@Controller
public class InstallGuideController {

    @GetMapping("/guida/iphone")
    public String iphone(Model model) {
        return guide(SignupPhone.IPHONE, model);
    }

    @GetMapping("/guida/android")
    public String android(Model model) {
        return guide(SignupPhone.ANDROID, model);
    }

    private static String guide(SignupPhone phone, Model model) {
        model.addAttribute("phone", phone.name().toLowerCase(Locale.ROOT));
        return "guide/install";
    }
}
