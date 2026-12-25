package com.ltx.trade;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
/** JWT 吊销：登出黑名单、改密码/管理员禁用递增 token 版本号使旧 token 立即失效。 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:authtest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "trade.message.dispatch-enabled=false", "trade.ratelimit.threshold=10000"})
@AutoConfigureMockMvc
class AuthRevocationTest {
    @Autowired MockMvc mvc;
    private final ObjectMapper json = new ObjectMapper();
    private String[] register() throws Exception {
        String name = "rev" + System.nanoTime();
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + name + "\",\"password\":\"secret123\",\"nickname\":\"吊销测试\"}"))
                .andExpect(status().isOk()).andReturn();
        var data = json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        return new String[]{name, data.path("token").asText(), String.valueOf(data.path("userId").asLong())};
    }
    private String login(String u, String p) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u + "\",\"password\":\"" + p + "\"}"))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data").path("token").asText();
    }
    @Test void logoutRevokesCurrentTokenOnly() throws Exception {
        String[] u = register();
        String otherSession = login(u[0], "secret123"); // 同账号另一会话 token（不同 jti）
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isOk());
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isUnauthorized());
        // 另一会话不受影响；未登录调用登出被拦截
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + otherSession))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/logout")).andExpect(status().isUnauthorized());
    }
    @Test void changePasswordRevokesOldTokensAndReturnsNew() throws Exception {
        String[] u = register();
        String otherSession = login(u[0], "secret123");
        // 旧密码错误拒绝
        mvc.perform(post("/api/auth/change-password").header("Authorization", "Bearer " + u[1])
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"wrong-pass\",\"newPassword\":\"newsecret456\"}"))
                .andExpect(status().isUnauthorized());
        MvcResult r = mvc.perform(post("/api/auth/change-password").header("Authorization", "Bearer " + u[1])
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"oldPassword\":\"secret123\",\"newPassword\":\"newsecret456\"}"))
                .andExpect(status().isOk()).andReturn();
        String newToken = json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("token").asText();
        assertNotEquals(u[1], newToken);
        // 改密前签发的全部 token 失效，返回的新 token 可用
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + otherSession))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk());
        // 旧密码不能再登录，新密码可以
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u[0] + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isUnauthorized());
        assertNotNull(login(u[0], "newsecret456"));
    }
    @Test void adminDisableRevokesTokensAndBlocksLogin() throws Exception {
        String[] u = register();
        String admin = login("admin", "admin123");
        // 普通用户无权禁用他人
        mvc.perform(put("/api/admin/users/" + u[2] + "/disable").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/users/" + u[2] + "/disable").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISABLED"))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + u[0] + "\",\"password\":\"secret123\"}"))
                .andExpect(status().isForbidden());
        // 启用后旧 token 仍失效（版本号已递增），重新登录可用
        mvc.perform(put("/api/admin/users/" + u[2] + "/enable").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("ACTIVE"));
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isUnauthorized());
        String fresh = login(u[0], "secret123");
        mvc.perform(get("/api/trade/orders/mine").header("Authorization", "Bearer " + fresh))
                .andExpect(status().isOk());
    }
    @Test void adminUserListHidesSecretsAndRequiresAdmin() throws Exception {
        String[] u = register();
        String admin = login("admin", "admin123");
        mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + u[1]))
                .andExpect(status().isForbidden());
        MvcResult r = mvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk()).andReturn();
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(body.contains("\"username\":\"" + u[0] + "\""), "列表应包含新注册用户");
        assertFalse(body.contains("passwordHash"), "列表不得外露密码哈希");
        assertFalse(body.contains("tokenVersion"), "列表不得外露 token 版本号");
    }
}
