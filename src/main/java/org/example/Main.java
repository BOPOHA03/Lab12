package org.example;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Посетитель ресторана – поток, который выбирает кассу и встаёт в очередь.
 */
class Customer implements Runnable {
    private static final AtomicInteger idGenerator = new AtomicInteger(1);
    private final int id;
    private final CashRegister[] registers;
    private final Random random = new Random();
    private volatile boolean isBeingServed = false;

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
            int chosen = random.nextInt(registers.length);
            registers[chosen].addCustomer(this);
            Simulation.drawScene(registers);
            System.out.println("Посетитель " + id + " встал в очередь кассы " + (chosen + 1));
            Simulation.waitForEnter();

            Thread.sleep(ThreadLocalRandom.current().nextInt(50, 200));

            if (!isBeingServed) {
                // Поиск самой короткой очереди
                int best = chosen;
                int minSize = registers[chosen].getQueueSize();
                for (int i = 0; i < registers.length; i++) {
                    int sz = registers[i].getQueueSize();
                    if (sz < minSize) {
                        minSize = sz;
                        best = i;
                    }
                }
                if (best != chosen) {
                    boolean removed = registers[chosen].removeCustomer(this);
                    if (removed) {
                        registers[best].addCustomer(this);
                        Simulation.drawScene(registers);
                        System.out.println("Посетитель " + id + " перешёл из кассы " + (chosen + 1) +
                                " в кассу " + (best + 1) + " (очередь: " + minSize + ")");
                        Simulation.waitForEnter();
                    } else {
                        Simulation.drawScene(registers);
                        System.out.println("Посетитель " + id + " не смог перейти (уже обслуживается)");
                        Simulation.waitForEnter();
                    }
                } else {
                    Simulation.drawScene(registers);
                    System.out.println("Посетитель " + id + " остался в кассе " + (chosen + 1));
                    Simulation.waitForEnter();
                }
            } else {
                Simulation.drawScene(registers);
                System.out.println("Посетитель " + id + " пропустил переход (уже в обслуживании)");
                Simulation.waitForEnter();
            }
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

    public CashRegister(int id) {
        this.id = id;
    }

    public void addCustomer(Customer customer) throws InterruptedException {
        queue.put(customer);
    }

    public boolean removeCustomer(Customer customer) {
        return queue.remove(customer);
    }

    public int getQueueSize() {
        return queue.size();
    }

    public List<Customer> getQueueCopy() {
        return new ArrayList<>(queue);
    }

    public void startWorking(ExecutorService executor) {
        executor.submit(() -> {
            while (isWorking) {
                try {
                    Customer customer = queue.take();
                    customer.setBeingServed(true);
                    synchronized (System.out) {
                        Simulation.drawScene(registersSupplier());
                        System.out.println("Касса " + id + " обслуживает посетителя " + customer.getId());
                        Simulation.waitForEnter();
                    }
                    Thread.sleep(ThreadLocalRandom.current().nextInt(100, 300));
                    customer.setBeingServed(false); // освобождаем
                    synchronized (System.out) {
                        Simulation.drawScene(registersSupplier());
                        System.out.println("Касса " + id + " закончила обслуживание " + customer.getId());
                        Simulation.waitForEnter();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        });
    }

    // Костыль для доступа к массиву касс внутри потока (передадим через замыкание)
    private CashRegister[] registersSupplier() {
        return Simulation.registers;
    }

    public void stop() {
        isWorking = false;
    }
}

/**
 * Главный класс – управляет симуляцией и отрисовкой.
 */
public class Simulation {
    public static CashRegister[] registers;

    private static final Object printLock = new Object();

    public static void drawScene(CashRegister[] regs) {
        synchronized (printLock) {
            clearConsole();
            System.out.println("=== РЕСТОРАН БЫСТРОГО ОБСЛУЖИВАНИЯ ===\n");
            for (int i = 0; i < regs.length; i++) {
                System.out.println("+------------+   Касса " + (i + 1) + "   +------------+");
                System.out.print("| Очередь: ");
                List<Customer> q = regs[i].getQueueCopy();
                if (q.isEmpty()) {
                    System.out.print("пусто");
                } else {
                    for (Customer c : q) {
                        System.out.print(c.getId() + " ");
                    }
                }
                System.out.println("   |");
                System.out.println("+------------+------------+------------+");
                System.out.println();
            }
        }
    }

    private static void clearConsole() {
        try {
            final String os = System.getProperty("os.name");
            if (os.contains("Windows")) {
                new ProcessBuilder("cmd", "/c", "cls").inheritIO().start().waitFor();
            } else {
                System.out.print("\033[H\033[2J");
                System.out.flush();
            }
        } catch (Exception e) {
            // Если не удалось очистить – просто пропустим
        }
    }

    public static void waitForEnter() {
        System.out.print("\nНажмите Enter для продолжения...");
        try {
            while (System.in.read() != '\n') {}
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public static void main(String[] args) throws InterruptedException {
        final int CASH_REGISTERS_COUNT = 3;
        final int CUSTOMERS_COUNT = 5;

        registers = new CashRegister[CASH_REGISTERS_COUNT];
        for (int i = 0; i < CASH_REGISTERS_COUNT; i++) {
            registers[i] = new CashRegister(i + 1);
        }

        ExecutorService service = Executors.newCachedThreadPool();

        for (CashRegister reg : registers) {
            reg.startWorking(service);
        }

        for (int i = 0; i < CUSTOMERS_COUNT; i++) {
            new Thread(new Customer(registers)).start();
            Thread.sleep(200);
        }

        Thread.sleep(15000);
        for (CashRegister reg : registers) {
            reg.stop();
        }
        service.shutdownNow();

        System.out.println("\nРазработчик: Парамонов С.В.");
        System.out.println("Дата получения: 28.02.2026");
        System.out.println("Дата сдачи: 11.03.2026");
    }
}