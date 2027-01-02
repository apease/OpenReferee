package org.openreferee.security;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.session.Session;
import org.springframework.stereotype.Service;

/**
 * Signs a user out everywhere by deleting their stored sessions, after their password is reset or
 * a locked account is reopened. Does nothing when sessions are not kept in an indexed store.
 */
@Service
public class SessionRevocation {

    private final ObjectProvider<FindByIndexNameSessionRepository<? extends Session>> sessions;

    public SessionRevocation(ObjectProvider<FindByIndexNameSessionRepository<? extends Session>> sessions) {
        this.sessions = sessions;
    }

    /** Deletes every session of the user signed in with this email. */
    public void revokeAll(String email) {
        sessions.ifAvailable(repository -> repository.findByPrincipalName(email).keySet()
                .forEach(repository::deleteById));
    }
}
