<#import "template.ftl" as layout>
<@layout.registrationLayout displayMessage=!messagesPerField.existsError('username','password'); section>
    <#if section = "header">
        ${msg("dsLoginTitle")}
    <#elseif section = "form">
        <form id="kc-form-login" class="ds-form" action="${url.loginAction}" method="post">
            <div class="ds-fields">
                <div class="ds-field">
                    <label for="username">${msg("dsEmail")}</label>
                    <input id="username" name="username" type="email" value="${(login.username!'')}"
                           placeholder="${msg('dsEmailPlaceholder')}" autocomplete="username" autofocus required
                           <#if messagesPerField.existsError('username','password')>aria-invalid="true" aria-describedby="input-error"</#if>>
                </div>
                <div class="ds-field">
                    <label for="password">${msg("dsPassword")}</label>
                    <input id="password" name="password" type="password"
                           placeholder="${msg('dsPasswordPlaceholder')}" autocomplete="current-password" required
                           <#if messagesPerField.existsError('username','password')>aria-invalid="true" aria-describedby="input-error"</#if>>
                    <#if messagesPerField.existsError('username','password')>
                        <span id="input-error" class="ds-error" role="alert">${kcSanitize(messagesPerField.getFirstError('username','password'))?no_esc}</span>
                    </#if>
                </div>
            </div>

            <div class="ds-actions">
                <#if realm.password && realm.registrationAllowed && !registrationDisabled??>
                    <a id="kc-registration" class="ds-btn ds-btn--link" href="${url.registrationUrl}">${msg("dsCreateAccount")}</a>
                </#if>
                <input type="hidden" id="id-hidden-input" name="credentialId" <#if auth.selectedCredential?has_content>value="${auth.selectedCredential}"</#if>>
                <button id="kc-login" class="ds-btn ds-btn--primary" type="submit" name="login">${msg("dsLoginSubmit")}</button>
            </div>
        </form>
    </#if>
</@layout.registrationLayout>
