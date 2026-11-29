FROM node:22-bookworm-slim AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
ARG API_BASE_URL
RUN if [ -n "$API_BASE_URL" ]; then npm run build:cloudflare; else npm run build -- --configuration production; fi

FROM nginx:alpine
COPY --from=build /app/dist/bank-app-frontend /usr/share/nginx/html
COPY nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
CMD ["nginx", "-g", "daemon off;"]
