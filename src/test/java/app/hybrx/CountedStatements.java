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
 */
@TestConfiguration
public class CountedStatements {

    public static final AtomicInteger STATEMENTS = new AtomicInteger();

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
                    if (name.equals("prepareStatement") || name.equals("createStatement")
                            || name.equals("prepareCall")) {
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
