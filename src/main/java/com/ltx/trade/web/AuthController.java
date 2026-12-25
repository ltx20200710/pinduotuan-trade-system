package com.ltx.trade.web;

import com.ltx.trade.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 认证接口：注册、登录、退出吊销 token、修改密码（旧 token 全部失效）。 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) { this.auth = auth; }

    public record AuthReq(String username, String password, String nickname) {}
    public record ChangePasswordReq(String oldPassword, String newPassword) {}

    @PostMapping("/register")
    public Api.Response<AuthService.LoginResult> register(@RequestBody AuthReq r) {
        return Api.ok(auth.register(r.username(), r.password(), r.nickname()));
    }

    @PostMapping("/login")
    public Api.Response<AuthService.LoginResult> login(@RequestBody AuthReq r) {
        return Api.ok(auth.login(r.username(), r.password()));
    }

    /** 退出登录：当前 token 立即吊销（黑名单），前端清掉本地 token 即可。 */
    @PostMapping("/logout")
    public Api.Response<String> logout(HttpServletRequest req) {
        String header = req.getHeader("Authorization");
        auth.logout(header != null && header.startsWith("Bearer ") ? header.substring(7) : "");
        return Api.ok("logged-out");
    }

    /** 修改密码：成功后旧 token 全部失效，返回新 token，前端须用返回值替换本地 token。 */
    @PostMapping("/change-password")
    public Api.Response<AuthService.LoginResult> changePassword(@RequestBody ChangePasswordReq r,
                                                                HttpServletRequest req) {
        return Api.ok(auth.changePassword(WebSupport.userId(req), r.oldPassword(), r.newPassword()));
    }
}
