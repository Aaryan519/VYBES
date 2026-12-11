FROM dart:stable AS build

WORKDIR /app
COPY pubspec.yaml ./
RUN dart pub get
COPY lib ./lib
COPY bin ./bin
RUN dart analyze && dart compile exe bin/server.dart -o bin/server

# Distroless nonroot runtime includes CA certificates for outbound HTTPS (Google X.509 certs & saavn_play).
FROM gcr.io/distroless/base-debian12:nonroot
COPY --from=build /app/bin/server /app/bin/server

ENV PORT=8080
ENV FIREBASE_PROJECT_ID=gen-lang-client-0495321550
ENV SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED=false
ENV TRUST_PROXY=true
EXPOSE 8080
USER nonroot:nonroot
ENTRYPOINT ["/app/bin/server"]
