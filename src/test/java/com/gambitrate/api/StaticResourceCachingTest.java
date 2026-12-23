package com.gambitrate.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RootController.class)
class StaticResourceCachingTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void staticResources_revalidateInsteadOfReturningNotModifiedFromJarTimestamp() throws Exception {
        mockMvc.perform(get("/app.js")
                        .header(HttpHeaders.IF_MODIFIED_SINCE, "Wed, 01 Jan 2031 00:00:00 GMT"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.LAST_MODIFIED))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")));

        mockMvc.perform(get("/index.html")
                        .header(HttpHeaders.IF_MODIFIED_SINCE, "Wed, 01 Jan 2031 00:00:00 GMT"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist(HttpHeaders.LAST_MODIFIED))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-cache")));
    }
}
