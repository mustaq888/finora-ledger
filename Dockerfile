FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY Finora.java .
ADD --checksum=sha256:157963d60ae66d607e09466e8c0cdf8087e9cb20d0159899ffca96bca2528460 https://repo.maven.apache.org/maven2/org/postgresql/postgresql/42.7.7/postgresql-42.7.7.jar pg.jar
RUN javac Finora.java
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/ .
ENTRYPOINT ["java","-Xmx192m","-cp",".:pg.jar","Finora"]
