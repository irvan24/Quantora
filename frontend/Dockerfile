# syntax=docker/dockerfile:1

FROM node:22-alpine AS deps
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci

FROM node:22-alpine AS build
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .
ARG API_URL=http://backend:8080
ARG NEXT_PUBLIC_AUTH_COOKIES=true
ARG NEXT_PUBLIC_SAPIO_PUBLIC_DEMO=true
ENV API_URL=$API_URL \
    NEXT_PUBLIC_AUTH_COOKIES=$NEXT_PUBLIC_AUTH_COOKIES \
    NEXT_PUBLIC_SAPIO_PUBLIC_DEMO=$NEXT_PUBLIC_SAPIO_PUBLIC_DEMO \
    NEXT_TELEMETRY_DISABLED=1
RUN npm run build

FROM node:22-alpine
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    HOSTNAME=0.0.0.0 \
    PORT=3001
RUN addgroup -S sapio && adduser -S sapio -G sapio
COPY --from=build /app/public ./public
COPY --from=build /app/.next/standalone ./
COPY --from=build /app/.next/static ./.next/static
USER sapio
EXPOSE 3001
CMD ["node", "server.js"]
