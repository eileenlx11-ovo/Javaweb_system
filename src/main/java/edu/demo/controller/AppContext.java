package edu.demo.controller;

import edu.demo.dao.*;
import edu.demo.service.*;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

public final class AppContext implements ServletContextListener {
    record Services(AuthService auth, CatalogService catalog, EnrollmentService enrollment,
                    NotificationService notifications, TeacherService teacher, AdminService admin) {}

    @Override public void contextInitialized(ServletContextEvent event) {
        var tx = new TransactionManager(DbConfig.load());
        var users = new JdbcUserDao(tx);
        var sessions = new JdbcSessionDao(tx);
        var terms = new JdbcTermDao(tx);
        var batches = new JdbcBatchDao(tx);
        var courses = new JdbcCourseDao(tx);
        var plans = new JdbcStudyPlanDao(tx);
        var records = new JdbcEnrollmentDao(tx);
        var favorites = new JdbcFavoriteDao(tx);
        var waiting = new JdbcWaitlistDao(tx);
        var notices = new JdbcNotificationDao(tx);
        var actions = new JdbcTeacherActionDao(tx);
        var logs = new JdbcOperationLogDao(tx);
        var rules = new SelectionRules(batches, plans);
        var auth = new AuthService(tx, users, sessions);
        var catalog = new CatalogService(tx, users, terms, batches, courses, plans, records, favorites, waiting, actions, rules);
        var enrollment = new EnrollmentService(tx, users, terms, courses, records, favorites, waiting, notices, rules);
        var teacher = new TeacherService(tx, users, terms, courses, records, waiting, notices, actions);
        var admin = new AdminService(tx, users, sessions, terms, batches, courses, records, waiting, notices,
                actions, logs, enrollment, rules);
        var services = new Services(auth, catalog, enrollment, new NotificationService(tx, notices), teacher, admin);
        event.getServletContext().setAttribute(Services.class.getName(), services);
    }

    @Override public void contextDestroyed(ServletContextEvent event) {
        event.getServletContext().removeAttribute(Services.class.getName());
        TransactionManager.releaseDrivers();
    }

    static Services services(ServletContext context) {
        return (Services) context.getAttribute(Services.class.getName());
    }

    static boolean databaseFailure(Exception error) { return error instanceof DataAccessException; }
}
