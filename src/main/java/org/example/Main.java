package org.example;

import java.util.Random;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Свободная касса. В ресторане быстрого обслуживания есть несколько
 * касс. Посетители стоят в очереди в конкретную кассу, но могут перейти
 * в другую очередь при уменьшении или исчезновении там очереди
 */

/**
 * Посетитель ресторана – поток, который выбирает кассу и встаёт в очередь.
 */
class Customer implements Runnable {
    private static final AtomicInteger idGenerator = new AtomicInteger(1);
    private final int id;
    private final CashRegister[] registers;
    private final Random random = new Random();
    private volatile boolean isBeingServed = false; // флаг: обслуживается ли уже

    public Customer(CashRegister[] registers) {
        this.id = idGenerator.getAndIncrement();
        this.registers = registers;
    }

    public int getId() {
        return id;
    }

    public boolean isBeingServed() {
        return isBeingServed;
    }

    public void setBeingServed(boolean served) {
        isBeingServed = served;
    }

    @Override
    public void run() {
        try {
            // Посетитель сначала встаёт в очередь к случайной кассе
            int chosen = random.nextInt(registers.length);
            registers[chosen].addCustomer(this);
            System.out.println("Посетитель " + id + " встал в очередь кассы " + (chosen + 1));

            // Имитация времени, в течение которого посетитель может перейти в другую очередь
            TimeUnit.MILLISECONDS.sleep(ThreadLocalRandom.current().nextInt(50, 200));

            // Если уже начали обслуживать – переход невозможен
            if (!isBeingServed) {
                // Проверяем, не стала ли другая касса свободнее
                int best = chosen;
                int minQueueSize = registers[chosen].getQueueSize();
                for (int i = 0; i < registers.length; i++) {
                    int size = registers[i].getQueueSize();
                    if (size < minQueueSize) {
                        minQueueSize = size;
                        best = i;
                    }
                }
                if (best != chosen) {
                    // Пытаемся удалить себя из очереди старой кассы
                    boolean removed = registers[chosen].removeCustomer(this);
                    if (removed) {
                        registers[best].addCustomer(this);
                        System.out.println("Посетитель " + id + " перешёл из кассы " + (chosen + 1) +
                                " в кассу " + (best + 1) + " (очередь: " + minQueueSize + ")");
                    } else {
                        System.out.println("Посетитель " + id + " не смог перейти (уже обслуживается)");
                    }
                }
            } else {
                System.out.println("Посетитель " + id + " пропустил переход (уже в обслуживании)");
            }
            // Посетитель теперь в очереди и будет обслужен кассой
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

/**
 * Касса – обслуживает очередь посетителей.
 */
class CashRegister {
    private final int id;
    private final BlockingQueue<Customer> queue = new LinkedBlockingQueue<>();
    private volatile boolean isWorking = true;
    private final Object queueLock = new Object();

    public CashRegister(int id) {
        this.id = id;
    }

    public void addCustomer(Customer customer) throws InterruptedException {
        queue.put(customer);
    }

    public boolean removeCustomer(Customer customer) {
        synchronized (queueLock) {
            return queue.remove(customer); // возвращает true, если элемент был удалён
        }
    }

    public int getQueueSize() {
        return queue.size();
    }

    public void startWorking(ExecutorService executor) {
        executor.submit(() -> {
            while (isWorking) {
                try {
                    Customer customer = queue.take(); // ждём клиента
                    // Помечаем, что клиент начал обслуживаться
                    customer.setBeingServed(true);
                    System.out.println("Касса " + id + " обслуживает посетителя " + customer.getId());
                    TimeUnit.MILLISECONDS.sleep(ThreadLocalRandom.current().nextInt(20, 100));
                    System.out.println("Касса " + id + " закончила обслуживание " + customer.getId());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });
    }

    public void stop() {
        isWorking = false;
    }
}

/**
 * Главный класс – моделирует работу ресторана со свободными кассами.
 */
public class Main {
    private static void slowPrint(String msg) throws InterruptedException {
        System.out.println(msg);
        Thread.sleep(15); // небольшая задержка для удобства чтения
    }

    public static void main(String[] args) throws InterruptedException {
        final int CASH_REGISTERS_COUNT = 3;
        final int CUSTOMERS_COUNT = 20;

        CashRegister[] registers = new CashRegister[CASH_REGISTERS_COUNT];
        for (int i = 0; i < CASH_REGISTERS_COUNT; i++) {
            registers[i] = new CashRegister(i + 1);
        }

        ExecutorService service = Executors.newCachedThreadPool();

        // Запускаем кассы
        for (CashRegister reg : registers) {
            reg.startWorking(service);
        }

        // Создаём посетителей
        for (int i = 0; i < CUSTOMERS_COUNT; i++) {
            new Thread(new Customer(registers)).start();
            Thread.sleep(50); // пауза между появлением посетителей
        }

        // Даём всем посетителям время обслужиться
        Thread.sleep(10000);

        // Завершаем работу
        for (CashRegister reg : registers) {
            reg.stop();
        }
        service.shutdownNow();

        System.out.println("\nРазработчик: Парамонов С.В.");
        System.out.println("Дата получения: 25.04.2026");
        System.out.println("Дата сдачи: 07.05.2026");
    }
}