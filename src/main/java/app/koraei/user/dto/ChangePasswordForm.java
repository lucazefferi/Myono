package app.koraei.user.dto;

import app.koraei.auth.service.PasswordPolicy;

import jakarta.validation.constraints.NotBlank;

/**
 * Backing object for the change-password form (RF-03).
 *
 * <p>Length and strength of {@code newPassword} are checked by {@code PasswordPolicy} in the
 * controller rather than with annotations here, so registration and password change share exactly
 * one definition of "acceptable password".
 */
public class ChangePasswordForm {

    @NotBlank(message = "{validation.password.current.required}")
    private String currentPassword;

    @NotBlank(message = "{validation.password.required}")
    private String newPassword;

    @NotBlank(message = "{validation.password.confirm.required}")
    private String confirmPassword;

    public boolean isNewPasswordConfirmed() {
        return newPassword != null && newPassword.equals(confirmPassword);
    }

    public String getCurrentPassword() {
        return currentPassword;
    }

    public void setCurrentPassword(String currentPassword) {
        this.currentPassword = currentPassword;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    public String getConfirmPassword() {
        return confirmPassword;
    }

    public void setConfirmPassword(String confirmPassword) {
        this.confirmPassword = confirmPassword;
    }
}
