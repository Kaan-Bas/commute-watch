# CommuteWatch roadmap

1. **Foundation — implemented.** Run the Java backend with PostgreSQL, versioned migrations, health reporting, automated tests and CI.
2. **Journey planning — implemented and live verified.** Search Dutch stations and retrieve travel advice with time zone and daylight saving handling.
3. **Disruptions — implemented and live verified.** Query NS disruptions, maintenance and advisories on demand. Filter by type, active status and station. WireMock covers all three NS integrations.
4. **Accounts and recurring commutes — implemented.** Register and sign in, manage a profile and owner-only commutes, configure weekly schedules and notification preferences, and calculate monitoring eligibility.
5. **Monitoring, alerts and notifications — implemented.** Combine scheduled NS checks and hourly Open-Meteo forecasts, record observations, evaluate travel rules and deliver in-app alerts with optional SMTP. Verify delivery with the deployment's SMTP provider before enabling email.
6. **Travel analytics.** Define retention, validate a source for actual journey outcomes and build reporting separately from forecast and estimate history.
7. **Web client.** Build a React and TypeScript interface for journeys, alerts and statistics.
