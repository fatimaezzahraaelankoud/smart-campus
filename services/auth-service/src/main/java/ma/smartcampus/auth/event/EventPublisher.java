package ma.smartcampus.auth.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import ma.smartcampus.auth.util.CorrelationId;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Publie les événements au format d'enveloppe commun (cahier 3.4), après le commit de la transaction.
 * Adaptateur local : à remplacer par EventEnvelope / Topics de `common` une fois leur API confirmée.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EventPublisher {

    public static final String USER_CREATED = "campus.user.created";
    public static final String USER_ROLE_CHANGED = "campus.user.role-changed";
    public static final String USER_DEACTIVATED = "campus.user.deactivated";
    public static final String PASSWORD_RESET_REQUESTED = "campus.auth.password-reset-requested";

    private static final String PRODUCER = "auth-service";

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;

    public void publish(String topic, String key, String eventType, Map<String, Object> payload) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", UUID.randomUUID().toString());
        envelope.put("eventType", eventType);
        envelope.put("occurredAt", Instant.now().toString());
        envelope.put("producer", PRODUCER);
        envelope.put("correlationId", CorrelationId.current());
        envelope.put("payload", payload);

        final String json;
        try {
            json = mapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Sérialisation de l'événement impossible", e);
        }

        Runnable send = () -> {
            try {
                kafka.send(topic, key, json).whenComplete((r, ex) -> {
                    if (ex != null) {
                        log.error("Échec de publication sur {} : {}", topic, ex.getMessage());
                    }
                });
            } catch (Exception ex) {
                log.error("Échec de publication sur {} : {}", topic, ex.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }
}
