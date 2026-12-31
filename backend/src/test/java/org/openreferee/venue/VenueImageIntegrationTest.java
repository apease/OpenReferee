package org.openreferee.venue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;

class VenueImageIntegrationTest extends IntegrationTest {

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "logo.png", "image/png", content);
    }

    private org.springframework.test.web.servlet.ResultActions upload(
            MockHttpSession as, long venueId, byte[] content) throws Exception {
        return mvc.perform(multipart("/api/venues/" + venueId + "/image").file(file(content)).with(csrf()).session(as));
    }

    @Test
    void editorsSetReplaceAndRemoveTheImage() throws Exception {
        long venueId = createVenue("JOURNAL");
        String editor = uniqueEmail();
        register(editor);
        grantRole(loginAdmin(), venueId, editor, "EDITOR");
        var session = login(editor, PASSWORD);

        upload(session, venueId, VenueImagesTest.image(1800, 600, "jpeg", BufferedImage.TYPE_INT_RGB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasImage").value(true));

        var first = mvc.perform(get("/api/venues/" + venueId + "/image").session(session))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "image/png"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-cache, private"))
                .andReturn().getResponse();
        BufferedImage stored = ImageIO.read(new ByteArrayInputStream(first.getContentAsByteArray()));
        assertThat(stored.getWidth()).isEqualTo(VenueImages.MAX_SIDE);
        assertThat(stored.getHeight()).isEqualTo(200);
        String etag = first.getHeader(HttpHeaders.ETAG);
        assertThat(etag).isNotBlank();
        mvc.perform(get("/api/venues/" + venueId + "/image").header(HttpHeaders.IF_NONE_MATCH, etag).session(session))
                .andExpect(status().isNotModified());

        upload(session, venueId, VenueImagesTest.image(100, 100, "png", BufferedImage.TYPE_INT_ARGB))
                .andExpect(status().isOk());
        var second = mvc.perform(get("/api/venues/" + venueId + "/image")
                        .header(HttpHeaders.IF_NONE_MATCH, etag).session(session))
                .andExpect(status().isOk())
                .andReturn().getResponse();
        assertThat(second.getHeader(HttpHeaders.ETAG)).isNotEqualTo(etag);

        var reader = login(uniqueRegistered(), PASSWORD);
        mvc.perform(get("/api/venues/" + venueId + "/image").session(reader)).andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + venueId).session(reader)).andExpect(jsonPath("$.hasImage").value(true));

        mvc.perform(delete("/api/venues/" + venueId + "/image").with(csrf()).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasImage").value(false));
        mvc.perform(get("/api/venues/" + venueId + "/image").session(session)).andExpect(status().isNotFound());
    }

    @Test
    void onlyEditorsOfTheVenueAndAdministratorsMayChangeIt() throws Exception {
        long venueId = createVenue("CONFERENCE");
        long otherVenue = createVenue("CONFERENCE");
        String reviewer = uniqueEmail();
        String otherEditor = uniqueEmail();
        register(reviewer);
        register(otherEditor);
        var admin = loginAdmin();
        grantRole(admin, venueId, reviewer, "REVIEWER");
        grantRole(admin, otherVenue, otherEditor, "EDITOR");
        byte[] png = VenueImagesTest.image(40, 40, "png", BufferedImage.TYPE_INT_ARGB);

        upload(login(reviewer, PASSWORD), venueId, png).andExpect(status().isForbidden());
        upload(login(otherEditor, PASSWORD), venueId, png).andExpect(status().isForbidden());
        mvc.perform(delete("/api/venues/" + venueId + "/image").with(csrf()).session(login(reviewer, PASSWORD)))
                .andExpect(status().isForbidden());
        upload(admin, venueId, png).andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + venueId + "/image")).andExpect(status().isUnauthorized());
    }

    @Test
    void refusesFilesThatAreNotImagesOrTooLarge() throws Exception {
        long venueId = createVenue("JOURNAL");
        var admin = loginAdmin();
        upload(admin, venueId, PDF).andExpect(status().isUnsupportedMediaType());
        upload(admin, venueId, new byte[(int) VenueService.MAX_IMAGE_BYTES + 1]).andExpect(status().isPayloadTooLarge());
        upload(admin, venueId, new byte[0]).andExpect(status().isBadRequest());
        mvc.perform(get("/api/venues/" + venueId).session(admin)).andExpect(jsonPath("$.hasImage").value(false));
    }

    private String uniqueRegistered() throws Exception {
        String email = uniqueEmail();
        register(email);
        return email;
    }
}
