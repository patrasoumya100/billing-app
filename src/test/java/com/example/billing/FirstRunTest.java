package com.example.billing;

import com.example.billing.repository.AppUserRepository;
import com.example.billing.service.AccessService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

@SpringBootTest(properties = "app.owner-password=")
@AutoConfigureMockMvc
@Transactional
class FirstRunTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AccessService accessService;
    @Autowired
    private AppUserRepository users;

    @Test
    void aNewInstallationAsksForAPasswordAndHasNoStandardOne() throws Exception {
        users.deleteAll();
        mvc.perform(get("/login")).andExpect(redirectedUrl("/first-run"));
        mvc.perform(formLogin().user("owner").password("Dubai@123")).andExpect(unauthenticated());

        // not from another computer, and not if the two differ or are short
        mvc.perform(post("/first-run").param("password", "secret1").param("again", "secret1")
                .with(request -> {
                    request.setRemoteAddr("192.168.1.20");
                    return request;
                }));
        mvc.perform(post("/first-run").param("password", "secret1").param("again", "secret2"));
        mvc.perform(post("/first-run").param("password", "abc").param("again", "abc"));
        assertFalse(accessService.hasOwner());

        mvc.perform(post("/first-run").param("password", "secret1").param("again", "secret1"))
                .andExpect(redirectedUrl("/login"));
        mvc.perform(formLogin().user("owner").password("secret1")).andExpect(authenticated().withRoles("OWNER"));
        // once set, it cannot be set again from here
        mvc.perform(post("/first-run").param("password", "other12").param("again", "other12"));
        mvc.perform(formLogin().user("owner").password("secret1")).andExpect(authenticated());
    }
}
