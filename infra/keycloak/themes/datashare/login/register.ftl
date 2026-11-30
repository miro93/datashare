<#import "template.ftl" as layout>
<#-- Seuls l'email et le mot de passe sont demandés (US03) : prénom et nom se renseigneront dans le profil. -->
<#assign emailValue = "">
<#list profile.attributes as attribute>
    <#if attribute.name == "email"><#assign emailValue = (attribute.value!'')></#if>
</#list>
<@layout.registrationLayout displayMessage=messagesPerField.exists('global'); section>
    <#if section = "header">
        ${msg("dsRegisterTitle")}
    <#elseif section = "form">
        <form id="kc-register-form" class="ds-form" action="${url.registrationAction}" method="post">
            <div class="ds-fields">
                <div class="ds-field">
                    <label for="email">${msg("dsEmail")}</label>
                    <input id="email" name="email" type="email" value="${emailValue}"
                           placeholder="${msg('dsEmailPlaceholder')}" autocomplete="email" autofocus required
                           <#if messagesPerField.existsError('email','username')>aria-invalid="true" aria-describedby="input-error-email"</#if>>
                    <#if messagesPerField.existsError('email','username')>
                        <span id="input-error-email" class="ds-error" role="alert">${kcSanitize(messagesPerField.getFirstError('email','username'))?no_esc}</span>
                    </#if>
                </div>
                <div class="ds-field">
                    <label for="password">${msg("dsPassword")}</label>
                    <input id="password" name="password" type="password"
                           placeholder="${msg('dsPasswordPlaceholder')}" autocomplete="new-password" required
                           aria-describedby="password-hint<#if messagesPerField.existsError('password')> input-error-password</#if>"
                           <#if messagesPerField.existsError('password','password-confirm')>aria-invalid="true"</#if>>
                    <span id="password-hint" class="ds-hint">${msg("dsPasswordHint")}</span>
                    <#if messagesPerField.existsError('password')>
                        <span id="input-error-password" class="ds-error" role="alert">${kcSanitize(messagesPerField.get('password'))?no_esc}</span>
                    </#if>
                </div>
                <div class="ds-field">
                    <label for="password-confirm">${msg("dsPasswordConfirm")}</label>
                    <input id="password-confirm" name="password-confirm" type="password"
                           placeholder="${msg('dsPasswordConfirmPlaceholder')}" autocomplete="new-password" required
                           <#if messagesPerField.existsError('password-confirm')>aria-invalid="true" aria-describedby="input-error-password-confirm"</#if>>
                    <#if messagesPerField.existsError('password-confirm')>
                        <span id="input-error-password-confirm" class="ds-error" role="alert">${kcSanitize(messagesPerField.get('password-confirm'))?no_esc}</span>
                    </#if>
                </div>
            </div>

            <div class="ds-actions">
                <a class="ds-btn ds-btn--link" href="${url.loginUrl}">${msg("dsAlreadyAccount")}</a>
                <button id="kc-register" class="ds-btn ds-btn--primary" type="submit">${msg("dsRegisterSubmit")}</button>
            </div>
        </form>
    </#if>
</@layout.registrationLayout>
