package org.openreferee.security;

import java.io.Serializable;
import org.openreferee.venue.VenueRole;

/**
 * An administrator's choice to see the site as a holder of one role in one venue. While it is set,
 * the administrator has that role there and no other role or administrator power anywhere.
 */
public record ViewAs(long venueId, VenueRole role) implements Serializable {

    /** The HTTP session attribute that holds the choice. */
    static final String SESSION_ATTRIBUTE = "openreferee.viewAs";
}
