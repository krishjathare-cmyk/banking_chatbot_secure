FROM node:22-bookworm-slim AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
ARG API_BASE_URL=https://banking-chatbot-secure.onrender.com
ENV API_BASE_URL=$API_BASE_URL
RUN npm run build:cloudflare
RUN npm run test:gateway
RUN npm run check:cloudflare

FROM node:22-bookworm-slim
WORKDIR /app
COPY --from=build /app/dist ./dist
COPY --from=build /app/.cloudflare ./.cloudflare
COPY --from=build /app/src/worker.js ./src/worker.js
COPY --from=build /app/scripts/serve.mjs ./scripts/serve.mjs
COPY --from=build /app/package.json ./package.json
ENV PORT=8081
USER node
EXPOSE 8081
CMD ["node","scripts/serve.mjs"]
