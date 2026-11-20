# Image de l'écran Angular, en 2 étapes :
# 1) « build » : Node compile l'appli en simples fichiers (HTML, JS, CSS) ;
# 2) « web » : nginx, un petit serveur web, sert ces fichiers et transmet /api/... au serveur Java.
# L'image finale ne contient ni Node, ni node_modules : seulement le site compilé.

FROM node:26-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npx ng build

FROM nginx:1.29-alpine AS web
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
EXPOSE 80
