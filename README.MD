# Lynskarp 20 August

Dette repositoriet inneholder en strukturert samling av arbeidsflyter for sikkerhetsanalyse og etterforskning i Microsoft Sentinel og Microsoft Defender XDR. Formålet er å støtte analytikere og sikkerhetsoperatører med en konsistent og verifiserbar metode for triage, KQL-utvikling, deteksjon, korrelasjon og visualisering.

Repoet er bygget rundt GitHub Copilot-instruksjoner, ferdige skill-workflows og prompts som er ment å brukes i operasjonelle sikkerhetsarbeidsprosesser. Det fokuserer på en evidensbasert tilnærming, hvor analyse og konklusjoner skal være forankret i data, ikke antakelser.

## Innhold

1. .github/copilot-instructions.md  
   Dette er hoveddokumentet for arbeidsflyten. Det beskriver krav til workspace-valg, KQL-forhåndssjekk, evidensbaserte analyser, format for utdata og retningslinjer for å unngå feilaktige antakelser.

2. .github/skills/  
   Repositoriet inneholder flere ferdige arbeidsflyter for ulike sikkerhetsdomener, blant annet:
   - user-investigation
   - computer-investigation
   - incident-investigation
   - ioc-investigation
   - authentication-tracing
   - ca-policy-investigation
   - kql-query-authoring
   - detection-authoring
   - mcp-usage-monitoring
   - honeypot-investigation
   - exposure-investigation
   - sentinel-ingestion-report
   - geomap-visualization
   - heatmap-visualization
   - scope-drift-detection for device, SPN og user

3. .github/prompts/  
   Dette området inneholder promptmaler som kan brukes til ulike domener som cloud, email, endpoint, identity og network. Formålet er å gi struktur til etterforskning og redusere behovet for ad-hoc analyse uten definert metodikk.

## Bruk

- Gå til en relevant skill under .github/skills/<skill>/SKILL.md når du har en konkret etterforskningsscenario.
- Følg retningslinjene i copilot-instructions.md før du kjører ad-hoc KQL eller gjør mer omfattende analyser.
- Bruk promptene i .github/prompts/ for å strukturere arbeidsflyten og sikre konsistent rapportering.

## Mål

Repoet er designet for å støtte operative sikkerhetsaktiviteter med fokus på:
- etterforskning av sikkerhetshendelser
- triage av varsler og incidenter
- korrelasjon av enheter, brukere, IP-adresser og hendelser
- KQL-basert analyse og validering
- dokumentasjon og kulturell standardisering av sikkerhetsarbeid

Dette er et verktøy for strukturert sikkerhetsarbeid og er ment å være nyttig i analyser hvor presisjon, sammenligning og datagrunnlag er avgjørende.

## Referanser

- https://github.com/markolauren/ResponseMCP
- https://github.com/stefanpems/ai-powered-soc
- https://github.com/SCStelz/security-investigator
- https://github.com/MHaggis/Security-Detections-MCP
- https://artificialanalysis.ai

Installer via Agent Package Manager fra GitHub-repoet: apm install https://github.com/msandbu/Lynskarp2026.git
