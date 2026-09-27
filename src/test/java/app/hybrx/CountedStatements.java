package app.hybrx;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Ogni istruzione che arriva al driver, contata: {@code prepareStatement}, {@code createStatement} e
 * {@code prepareCall} sulle connessioni del {@code DataSource} vero.
 *
 * <p>Le statistiche di Hibernate vedono solo le sue istruzioni, e metà delle query di qui passano da
 * {@code JdbcTemplate}. Una IT che vuole sapere quante andate e ritorno costa una pagina o un gesto
 * importa questa configurazione ({@code @Import}) e legge {@link #STATEMENTS}. Era dentro
 * {@code TheHomeCountsItsQueriesIT}; la seconda prova che ne aveva bisogno l'ha portata qui invece di
 * copiarla (scan, giro 5).
 *
 * <p><b>Solo le istruzioni del thread che conta</b> ({@link #startOnThisThread()}). Il contatore è
 * statico, e nella corsa intera delle IT restano vivi nella stessa JVM altri contesti di Spring che
 * importano questa configurazione, con i loro poller in sottofondo: il 27/09 la home ne ha contate due
 * in più alla prima apertura e due alla seconda (56 e 46 invece di 54 e 44), rossa sulla soglia con un
 * cambiamento di solo CSS. MockMvc e i servizi chiamati dalla prova girano sul thread della prova.
 */
@TestConfiguration
public class CountedStatements {

    public static final AtomicInteger STATEMENTS = new AtomicInteger();

    private static volatile Thread counted;

    /** Azzera il contatore e conta da qui in poi solo le istruzioni di questo thread. */
    public static void startOnThisThread() {
        counted = Thread.currentThread();
        STATEMENTS.set(0);
    }

    @Bean
    static BeanPostProcessor countStatements() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                return bean instanceof DataSource source ? counting(source) : bean;
            }
        };
    }

    private static DataSource counting(DataSource target) {
        return (DataSource) Proxy.newProxyInstance(DataSource.class.getClassLoader(),
                new Class<?>[] {DataSource.class}, (proxy, method, args) -> {
                    Object result = invoke(target, method, args);
                    return result instanceof Connection connection ? counting(connection) : result;
                });
    }

    private static Connection counting(Connection target) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                    String name = method.getName();
                    if ((name.equals("prepareStatement") || name.equals("createStatement")
                            || name.equals("prepareCall")) && Thread.currentThread() == counted) {
                        STATEMENTS.incrementAndGet();
                    }
                    return invoke(target, method, args);
                });
    }

    private static Object invoke(Object target, java.lang.reflect.Method method, Object[] args)
            throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
