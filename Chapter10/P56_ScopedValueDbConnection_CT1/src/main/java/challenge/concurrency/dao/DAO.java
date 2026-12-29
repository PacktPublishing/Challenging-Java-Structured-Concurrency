package challenge.concurrency.dao;

public sealed interface DAO permits DAOImpl {

    void sqlOperation1();
    String sqlOperation2();
}