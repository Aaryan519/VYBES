FROM node:22-alpine

WORKDIR /app
COPY package.json server.mjs ./

ENV NODE_ENV=production
ENV PORT=8081
ENV HOST=0.0.0.0
ENV TRUST_PROXY=true
ENV SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED=false

USER node
EXPOSE 8081

CMD ["node", "server.mjs"]
