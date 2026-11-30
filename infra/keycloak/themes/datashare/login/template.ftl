<#-- Mise en page commune à toutes les pages de connexion DataShare (maquettes Figma). -->
<#macro registrationLayout bodyClass="" displayInfo=false displayMessage=true displayRequiredFields=false>
<!DOCTYPE html>
<html lang="${(locale.currentLanguageTag)!'fr'}">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <meta name="robots" content="noindex, nofollow">
    <title>${msg("loginTitle",(realm.displayName!'DataShare'))}</title>
    <#if properties.styles?has_content>
        <#list properties.styles?split(' ') as style>
            <link href="${url.resourcesPath}/${style}" rel="stylesheet">
        </#list>
    </#if>
</head>
<body>
<div class="ds-page">
    <header class="ds-header">
        <div class="ds-header__inner">
            <#if client?? && client.baseUrl?has_content>
                <a class="ds-brand" href="${client.baseUrl}">${msg("dsBrand")}</a>
            <#else>
                <span class="ds-brand">${msg("dsBrand")}</span>
            </#if>
            <a class="ds-btn ds-btn--dark" href="${url.loginUrl}">${msg("dsHeaderLogin")}</a>
        </div>
    </header>

    <main class="ds-main">
        <div class="ds-card">
            <h1 class="ds-card__title"><#nested "header"></h1>

            <#if displayMessage && message?has_content && (message.type != 'warning' || !isAppInitiatedAction??)>
                <div class="ds-alert ds-alert--${message.type}" role="alert">${kcSanitize(message.summary)?no_esc}</div>
            </#if>

            <#nested "form">

            <#if displayInfo>
                <div class="ds-info"><#nested "info"></div>
            </#if>
        </div>
    </main>

    <footer class="ds-footer">
        <div class="ds-footer__inner">${msg("dsCopyright")?no_esc}</div>
    </footer>
</div>
</body>
</html>
</#macro>
