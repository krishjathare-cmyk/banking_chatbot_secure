FROM mcr.microsoft.com/playwright:v1.65.1-noble
WORKDIR /checks
RUN npm init -y && npm install --save-exact playwright@1.65.1
COPY bank-workflows.mjs ./bank-workflows.mjs
CMD ["node","bank-workflows.mjs"]