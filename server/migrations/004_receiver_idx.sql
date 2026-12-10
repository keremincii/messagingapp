-- Sohbet listesi ve okunmamış sayısı "bana gelen mesajlar" diye arar.
CREATE INDEX messages_receiver_idx ON messages (receiver_id, sender_id, id);
