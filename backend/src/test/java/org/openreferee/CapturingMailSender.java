package org.openreferee;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Records outgoing mail instead of sending it, and can be told to fail like an unreachable server. */
public class CapturingMailSender extends JavaMailSenderImpl {

    public final List<SimpleMailMessage> sent = new CopyOnWriteArrayList<>();
    public volatile boolean failing;

    @Override
    public void send(SimpleMailMessage message) {
        send(new SimpleMailMessage[] {message});
    }

    @Override
    public void send(SimpleMailMessage... messages) {
        if (failing) {
            throw new MailSendException("Connection refused: SMTP server unavailable");
        }
        sent.addAll(List.of(messages));
    }

    public List<SimpleMailMessage> to(String email) {
        return sent.stream().filter(m -> List.of(m.getTo()).contains(email)).toList();
    }
}
