package app.myono.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/**
 * Tells every page whether the tester path is on ({@code app.tester.gate}), so the menu shows «Il test» only then. Off since
 * 02/01: the row led to a non-disclosure agreement nobody is asked to sign any more.
 */
@ControllerAdvice(annotations = Controller.class)
public class TesterPathAdvice {

    private final boolean on;

    public TesterPathAdvice(@Value("${app.tester.gate:true}") boolean on) {
        this.on = on;
    }

    @ModelAttribute("testerPath")
    public boolean testerPath() {
        return on;
    }
}
