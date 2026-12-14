# Spring Boot Product Service

## Configuration

The service reads an optional `.env` file from its working directory. Copy the example file and set the connection values for your environment:

```sh
cp .env.example .env
```

`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `USER_SERVICE_HOST`, `USER_SERVICE_PORT`, and `KAFKA_BOOTSTRAP_SERVERS` are required. `GRPC_SERVER_PORT` defaults to `2003`. Values supplied through the process environment take precedence over values in `.env`.

Start the service from this directory so Spring Boot can find `.env`:

```sh
./gradlew bootRun
```

The same values can be supplied as environment variables instead of using a file. For Docker, pass the file at runtime rather than copying credentials into the image:

```sh
docker build -f spring-boot-product/Dockerfile -t product-service .
docker run --env-file spring-boot-product/.env -p 2003:2003 product-service
```

For container-to-container connections, update the host values in `.env` to the appropriate Docker service names; `localhost` refers to the product container itself.