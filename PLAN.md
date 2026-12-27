# CommuteWatch roadmap

1. **Foundation — implemented.** Run the Java backend with PostgreSQL, versioned migrations, health reporting, automated tests and CI.
2. **Journey planning — implemented and live verified.** Search Dutch stations and retrieve travel advice with time zone and daylight saving handling.
3. **Disruptions — implemented and live verified.** Query NS disruptions, maintenance and advisories on demand. Filter by type, active status and station. WireMock covers all three NS integrations.
4. **Accounts and recurring commutes — implemented.** Register and sign in, manage a profile and owner-only commutes, configure weekly schedules and notification preferences, and calculate monitoring eligibility.
5. **Monitoring and alerts.** Run scheduled checks for eligible commutes, evaluate delays and disruptions, deduplicate alerts and deliver them through enabled channels.
6. **Travel context and history.** Add Open-Meteo forecasts and aggregate historical journey outcomes with a defined retention policy.
7. **Web client.** Build a React and TypeScript interface for journeys, alerts and statistics.
