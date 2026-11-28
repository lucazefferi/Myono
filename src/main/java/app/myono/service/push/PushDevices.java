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

    /** Se l'interruttore dell'atleta è acceso. */
    public boolean switchedOn(UUID userId) {
        return devices.switchedOn(userId);
    }

    /** Accende o spegne l'interruttore; spento, i telefoni dell'atleta se ne vanno tutti. */
    public void switchTo(UUID userId, boolean on) {
        devices.switchTo(userId, on);
    }
}
