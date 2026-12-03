package ca.sheridancollege.restfulhousekeeping.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import ca.sheridancollege.restfulhousekeeping.beans.Role;
import ca.sheridancollege.restfulhousekeeping.beans.User;
import ca.sheridancollege.restfulhousekeeping.repositories.PhotoRepository;
import ca.sheridancollege.restfulhousekeeping.repositories.PropertyRepository;
import ca.sheridancollege.restfulhousekeeping.repositories.UserRepository;

// users can only change their own profile picture
@ExtendWith(MockitoExtension.class)
class PhotoServiceProfileTests {

    @Mock ImageKitService imageKitService;
    @Mock PhotoRepository photoRepository;
    @Mock UserRepository userRepository;
    @Mock PropertyRepository propertyRepository;
    @Mock PropertyResponseService propertyResponseService;
    @InjectMocks PhotoService photoService;

    private final MockMultipartFile picture = new MockMultipartFile(
            "file", "me.jpg", "image/jpeg", new byte[] {1, 2, 3});

    @Test
    void cannotChangeSomeoneElsesProfilePicture() {
        User robert = User.builder().id(2L).username("robert").role(Role.CLEANER).build();

        // robert (id 2) tries to change sophie's (id 1) picture
        assertThatThrownBy(() -> photoService.replaceProfilePhoto(1L, picture, robert))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        // nothing gets uploaded or saved
        verifyNoInteractions(imageKitService);
        verify(userRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void loggedOutUserCannotChangeAProfilePicture() {
        assertThatThrownBy(() -> photoService.replaceProfilePhoto(1L, picture, null))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(error -> assertThat(((ResponseStatusException) error).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verifyNoInteractions(imageKitService);
    }
}