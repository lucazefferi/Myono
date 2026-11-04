package app.hybrx.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import app.hybrx.service.ReleaseNumber;

/**
 * La versione del sito per il logo di ogni pagina ({@code fragments/brand :: version}), da {@link ReleaseNumber}: un campo
 * letto in memoria, nessuna query per richiesta.
 */
@ControllerAdvice(annotations = Controller.class)
public class ReleaseNumberAdvice {

    private final ReleaseNumber release;

    public ReleaseNumberAdvice(ReleaseNumber release) {
        this.release = release;
    }

    @ModelAttribute("appVersion")
    public String appVersion() {
        return release.label();
    }
}
