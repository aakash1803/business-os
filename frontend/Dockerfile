# Build from this folder:
#   docker build -t business-os-frontend --build-arg VITE_API_BASE_URL=http://localhost:9122 .
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# Vite writes these into the files it builds, so a different address needs a new image.
ARG VITE_API_BASE_URL=http://localhost:9122
ARG VITE_FRONTEND_BASE_URL=
ENV VITE_API_BASE_URL=$VITE_API_BASE_URL
ENV VITE_FRONTEND_BASE_URL=$VITE_FRONTEND_BASE_URL
RUN npm run build

FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
