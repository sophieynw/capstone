package ca.sheridancollege.restfulhousekeeping.controllers;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ca.sheridancollege.restfulhousekeeping.beans.Role;
import ca.sheridancollege.restfulhousekeeping.beans.User;
import ca.sheridancollege.restfulhousekeeping.config.JwtAuthenticationFilter;
import ca.sheridancollege.restfulhousekeeping.config.SecurityConfig;
import ca.sheridancollege.restfulhousekeeping.models.UserResponse;
import ca.sheridancollege.restfulhousekeeping.repositories.SlotRepository;
import ca.sheridancollege.restfulhousekeeping.repositories.UserRepository;
import ca.sheridancollege.restfulhousekeeping.services.PhotoService;
import ca.sheridancollege.restfulhousekeeping.services.UserResponseService;

// checks that users can only change their own account,
// and only managers can remove someone from their team
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = {UserControllerSecurityTests.TestConfig.class, SecurityConfig.class})
class UserControllerSecurityTests {

    @Autowired WebApplicationContext context;
    @Autowired UserResponseService userResponseService;
    @Autowired UserRepository userRepository;
    MockMvc mvc;

    User sophie = user(1L, "sophie", Role.MANAGER);
    User robert = user(2L, "robert", Role.CLEANER);

    @BeforeEach
    void setUp() {
        reset(userResponseService, userRepository);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    // ---- editing profiles ----

    @Test
    void userCannotEditSomeoneElsesProfile() throws Exception {
        mvc.perform(as(robert, patch("/cleaners/1").content(profileBody())))
                .andExpect(status().isForbidden());

        verify(userResponseService, never()).updateUser(anyLong(), any());
    }

    @Test
    void userCanEditTheirOwnProfile() throws Exception {
        when(userResponseService.updateUser(eq(2L), any()))
                .thenReturn(Optional.of(UserResponse.builder().id(2L).firstName("Rob").build()));

        mvc.perform(as(robert, patch("/cleaners/2").content(profileBody())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Rob"));

        verify(userResponseService).updateUser(eq(2L), any());
    }

    @Test
    void loggedOutUserCannotEditAnyProfile() throws Exception {
        mvc.perform(patch("/cleaners/2").contentType(MediaType.APPLICATION_JSON).content(profileBody()))
                .andExpect(status().isForbidden());

        verify(userResponseService, never()).updateUser(anyLong(), any());
    }

    // ---- removing team members ----

    @Test
    void cleanerCannotRemoveSomeoneFromATeam() throws Exception {
        mvc.perform(as(robert, delete("/cleaners/3"))).andExpect(status().isForbidden());

        verify(userResponseService, never()).removeCleanerFromTeam(anyLong(), any());
    }

    @Test
    void managerCanRemoveACleanerFromTheirTeam() throws Exception {
        mvc.perform(as(sophie, delete("/cleaners/2"))).andExpect(status().isNoContent());

        verify(userResponseService).removeCleanerFromTeam(eq(2L), any());
    }

    // ---- removed endpoint ----

    @Test
    void createUserEndpointNoLongerExists() throws Exception {
        // POST /cleaners used to let any logged-in user create accounts
        mvc.perform(as(robert, post("/cleaners").content(
                "{\"username\":\"hacker\",\"password\":\"password\",\"role\":\"MANAGER\"}")))
                .andExpect(status().is4xxClientError());

        verify(userRepository, never()).save(any());
    }

    private MockHttpServletRequestBuilder as(User user, MockHttpServletRequestBuilder request) {
        Authentication auth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
        return request.with(authentication(auth)).contentType(MediaType.APPLICATION_JSON);
    }

    private static String profileBody() {
        return "{\"firstName\":\"Rob\",\"lastName\":\"Fleming\",\"email\":\"robert@test.com\",\"phoneNumber\":\"9055551234\"}";
    }

    private static User user(Long id, String username, Role role) {
        return User.builder().id(id).username(username).firstName(username)
                .lastName("Test").role(role).build();
    }

    @Configuration
    @EnableWebMvc
    @Import(UserController.class)
    static class TestConfig {
        @Bean UserRepository userRepository() { return mock(UserRepository.class); }
        @Bean SlotRepository slotRepository() { return mock(SlotRepository.class); }
        @Bean UserResponseService userResponseService() { return mock(UserResponseService.class); }
        @Bean PhotoService photoService() { return mock(PhotoService.class); }
        @Bean JwtAuthenticationFilter jwtAuthenticationFilter() {
            // tests log users in with Spring Security's test helpers, not real tokens
            return new JwtAuthenticationFilter(null, null);
        }
        @Bean AuthenticationProvider authenticationProvider() {
            return new AuthenticationProvider() {
                public Authentication authenticate(Authentication auth) { return auth; }
                public boolean supports(Class<?> type) { return false; }
            };
        }
    }
}