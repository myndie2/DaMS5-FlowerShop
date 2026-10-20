# Kafka en local

## Choix de configuration

Le développement local utilise un broker Kafka en mode KRaft.

Le topic `logs` possède :
- une partition, suffisante pour l’unique consommateur LogService prévu ;
- un facteur de réplication de 1, car un seul broker est disponible.

## Premier démarrage

```bash
docker run -d \
  --name flowershop-kafka \
  -p 127.0.0.1:9092:9092 \
  apache/kafka:4.0.0
```

Vérifier le démarrage :

```bash
docker logs --tail 40 flowershop-kafka
```

## Créer le topic

À exécuter une seule fois :

```bash
docker exec flowershop-kafka \
  /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server localhost:9092 \
  --create \
  --topic logs \
  --partitions 1 \
  --replication-factor 1
```

## Vérifier le topic

```bash
docker exec flowershop-kafka \
  /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server localhost:9092 \
  --describe \
  --topic logs
```

Résultat attendu : `PartitionCount: 1` et `ReplicationFactor: 1`.

## Arrêter et redémarrer

```bash
docker stop flowershop-kafka
docker start flowershop-kafka
```

## Topic des messages non traités

Les messages non traités sont envoyés dans `logs-dlt`.

Pour préparer ce topic lors d’une nouvelle installation :

```bash
docker exec flowershop-kafka \
  /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server localhost:9092 \
  --create \
  --topic logs-dlt \
  --partitions 1 \
  --replication-factor 1
```

Un message présent dans ce topic n’est pas nécessairement enregistré
dans PostgreSQL. Sa présence exige une analyse avant une éventuelle reprise.
