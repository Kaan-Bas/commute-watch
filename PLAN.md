# CommuteWatch roadmap

1. **Foundation — implemented.** Run the Java backend with PostgreSQL, versioned migrations, health reporting, automated tests and CI.
2. **Journey planning.** Integrate NS station and timetable data. Model recurring journeys and handle Dutch local time and daylight saving transitions.
3. **Passenger accounts.** Introduce authentication and enforce ownership of saved journeys before enabling multi-user access.
4. **Monitoring and alerts.** Check relevant departures for disruptions and delays. Apply passenger preferences and prevent duplicate notifications.
5. **Travel context and history.** Add Open-Meteo forecasts and aggregate historical journey outcomes with a defined retention policy.
6. **Web client.** Build a React and TypeScript interface for journeys, alerts and statistics.
