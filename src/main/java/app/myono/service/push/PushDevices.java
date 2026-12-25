package app.myono.service.push;

import java.util.UUID;

import org.springframework.stereotype.Service;

import app.myono.model.PushPlatform;
import app.myono.repository.PushDeviceRepository;
import app.myono.util.IdGenerator;

/**
 * I telefoni delle notifiche e l'interruttore, per chi sta sopra al repository (27/11): il controller delle notifiche, «I tuoi
 * consensi», l'uscita. Le regole stanno nel repository (un codice, un telefono, un atleta; al più cinque per atleta); qui
 * solo il passaggio, come vuole la divisione in strati.
 */
@Service
public class PushDevices {

    private final PushDeviceRepository devices;
    private final IdGenerator ids;

    public PushDevices(PushDeviceRepository devices, IdGenerator ids) {
        this.devices = devices;
        this.ids = ids;
    }

    /** Registra il telefono per l'atleta, o lo passa a lui. */
    public void register(UUID userId, PushPlatform platform, String token) {
        devices.register(userId, platform, token, ids.newId());
    }

    /** Toglie il telefono dell'atleta; uno di un altro non si tocca. */
    public void forget(UUID userId, String token) {
        devices.forget(userId, token);
    }

    /** Takes a phone off the notifications by its code, whoever it was registered for: the sign-out, also without a session. */
    public void forgetToken(String token) {
        devices.forgetToken(token);
    }

    /**
     * Toglie tutti i telefoni dell'atleta (revisione del 28/11): quando si chiudono le sue altre sessioni, al cambio della
     * password, chi veniva chiuso fuori non deve continuare a leggere i messaggi del coach sulla schermata di blocco.
     */
    public void forgetAll(UUID userId) {
        devices.forgetAll(userId);
    }

    /** Se l'interruttore dell'atleta è acceso. */
    public boolean switchedOn(UUID userId) {
        return devices.switchedOn(userId);
    }

    /** Accende o spegne l'interruttore; spento, i telefoni dell'atleta se ne vanno tutti. */
    public void switchTo(UUID userId, boolean on) {
        devices.switchTo(userId, on);
    }
}
