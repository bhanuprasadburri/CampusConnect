package com.campusconnect.campus;

import com.campusconnect.campus.CampusRecords.*;
import com.campusconnect.model.*;
import com.campusconnect.exception.*;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static com.campusconnect.campus.CampusSupport.*;
import static com.campusconnect.model.Role.*;

@Service @RequiredArgsConstructor
public class CampusServices {
    private final CampusStore db;
    private final CampusSupport auth;
    @Value("${app.library.loan-days:14}") private int loanDays;
    @Value("${app.library.daily-fine:5.00}") private BigDecimal dailyFine;

    @Transactional(readOnly=true)
    public Map<String,Object> overview(String username,String module){
        User a=auth.actor(username);
        String inst=a.getInstitutionId(); boolean learner=auth.is(a,ROLE_STUDENT,ROLE_PARENT);
        Set<String> ward=learner?auth.wards(a):Set.of();
        return switch(module){
            case "library" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT,ROLE_LIBRARIAN);
                var loans=db.list(Loan.class,inst);
                var books=db.list(Book.class,inst);
                yield row("books",books.stream().map(b->row("id",b.id,"title",b.title,"isbn",b.isbn,"author",b.author,"category",b.category,"copies",b.copies,"available",b.copies-loans.stream().filter(l->l.bookId.equals(b.id)&&l.status.equals("ISSUED")).count(),"resourceUrl",b.resourceUrl)).toList(),
                    "loans",loans.stream().filter(l->!learner||ward.contains(l.studentId)).map(l->row("id",l.id,"book",books.stream().filter(b->b.id.equals(l.bookId)).findFirst().map(b->b.title).orElse("Book"),"student",auth.name(a,l.studentId),"status",l.status,"dueDate",l.dueDate,"returnDate",l.returnDate,"feeId",l.feeId,"fine",l.status.equals("ISSUED")&&l.dueDate!=null?dailyFine.multiply(BigDecimal.valueOf(Math.max(0,java.time.temporal.ChronoUnit.DAYS.between(l.dueDate,LocalDate.now())))):BigDecimal.ZERO)).toList(),"students",learner?List.of():auth.roster(a));
            }
            case "hostel" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT,ROLE_WARDEN);
                var allocations=db.list(HostelAllocation.class,inst);
                var rooms=db.list(Room.class,inst);
                yield row("rooms",rooms.stream().map(r->row("id",r.id,"hostel",r.hostel,"room",r.room,"capacity",r.capacity,"available",r.capacity-allocations.stream().filter(x->x.active&&x.roomId.equals(r.id)).count(),"fee",r.fee)).toList(),
                    "allocations",allocations.stream().filter(x->!learner||ward.contains(x.studentId)).map(x->row("id",x.id,"student",auth.name(a,x.studentId),"room",rooms.stream().filter(r->r.id.equals(x.roomId)).findFirst().map(r->r.hostel+" / "+r.room).orElse("Room"),"startDate",x.startDate,"active",x.active,"feeId",x.feeId)).toList(),
                    "requests",db.list(HostelRequest.class,inst).stream().filter(x->!learner||ward.contains(x.studentId)).map(x->row("id",x.id,"student",auth.name(a,x.studentId),"category",x.category,"reason",x.reason,"from",x.fromDate,"to",x.toDate,"status",x.status,"remarks",x.remarks)).toList(),"students",learner?List.of():auth.roster(a));
            }
            case "transport" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT,ROLE_TRANSPORT);
                var allocations=db.list(TransportAllocation.class,inst);
                var routes=db.list(Route.class,inst);
                Set<String> assigned=new HashSet<>();allocations.stream().filter(x->x.active&&ward.contains(x.studentId)).forEach(x->assigned.add(x.routeId));
                yield row("routes",routes.stream().map(r->row("id",r.id,"name",r.name,"vehicle",r.vehicle,"driver",learner?null:r.driver,"stops",r.stops,"fee",r.fee,"latitude",!learner||assigned.contains(r.id)?r.latitude:null,"longitude",!learner||assigned.contains(r.id)?r.longitude:null,"locationAt",!learner||assigned.contains(r.id)?r.locationAt:null,"alert",!learner||assigned.contains(r.id)?r.alert:null)).toList(),
                    "allocations",allocations.stream().filter(x->!learner||ward.contains(x.studentId)).map(x->row("id",x.id,"student",auth.name(a,x.studentId),"route",routes.stream().filter(r->r.id.equals(x.routeId)).findFirst().map(r->r.name).orElse("Route"),"stop",x.stop,"active",x.active,"feeId",x.feeId)).toList(),"students",learner?List.of():auth.roster(a));
            }
            case "events" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT,ROLE_FACULTY,ROLE_COORDINATOR,ROLE_HOD,ROLE_PRINCIPAL,ROLE_ADMIN,ROLE_ALUMNI,ROLE_MANAGEMENT,ROLE_INSTRUCTOR);
                var regs=db.list(Registration.class,inst);
                String department=auth.is(a,ROLE_STUDENT)?auth.own(a).getDepartment():a.getDepartment();
                boolean global=auth.is(a,ROLE_ADMIN,ROLE_PRINCIPAL,ROLE_MANAGEMENT);
                yield row("events",db.list(Event.class,inst).stream().filter(e->e.published&&(global||e.department==null||Objects.equals(e.department,department))).map(e->row("id",e.id,"title",e.title,"category",e.category,"venue",e.venue,"description",e.description,"startsAt",e.startsAt,"endsAt",e.endsAt,"capacity",e.capacity,"registered",regs.stream().filter(r->r.eventId.equals(e.id)&&r.active).count(),"myRegistration",regs.stream().anyMatch(r->r.eventId.equals(e.id)&&r.active&&r.userId.equals(a.getId())))).toList());
            }
            case "grievances" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT,ROLE_ADMIN,ROLE_PRINCIPAL,ROLE_HOD);
                yield row("grievances",db.list(Grievance.class,inst).stream().filter(g->canRead(a,g)).map(g->row("id",g.id,"category",g.category,"description",g.description,"status",g.status,"confidential",g.confidential,"assigned",g.assignedRole,"dueAt",g.dueAt,"escalated",!g.status.equals("CLOSED")&&Instant.now().isAfter(g.dueAt),"response",g.response)).toList());
            }
            case "leave" -> {
                auth.actor(username,ROLE_FACULTY,ROLE_INSTRUCTOR,ROLE_COORDINATOR,ROLE_HOD,ROLE_PRINCIPAL);
                yield row("leaves",db.list(Leave.class,inst).stream().filter(l->l.userId.equals(a.getId())||auth.is(a,ROLE_PRINCIPAL)||auth.is(a,ROLE_HOD)&&Objects.equals(a.getDepartment(),l.department)).map(l->row("id",l.id,"staff",auth.users.findById(l.userId).map(User::getUsername).orElse("Staff"),"category",l.category,"from",l.fromDate,"to",l.toDate,"reason",l.reason,"status",l.status,"remarks",l.remarks)).toList());
            }
            default -> throw new ResourceNotFoundException("Unknown campus module");
        };
    }
    private boolean canRead(User a,Grievance g){
        if(g.userId.equals(a.getId()))return true;
        if(auth.is(a,ROLE_PRINCIPAL))return true;
        if(g.confidential)return false;
        if(auth.is(a,ROLE_ADMIN))return true;
        if(auth.is(a,ROLE_HOD)&&"ROLE_HOD".equals(g.assignedRole)){
            return auth.users.findById(g.userId).filter(u->Objects.equals(u.getDepartment(),a.getDepartment())&&u.getDepartment()!=null).isPresent()
                ||auth.students.findByUserId(g.userId).filter(s->Objects.equals(s.getDepartment(),a.getDepartment())).isPresent();
        }
        return false;
    }
    @Transactional
    public Map<String,Object> action(String username,String module,String command,Map<String,Object> d){
        User a=auth.actor(username); String inst=a.getInstitutionId();
        db.lockInstitution(inst);
        String id=switch(module+"/"+command){
            case "library/add-book" -> {
                auth.actor(username,ROLE_LIBRARIAN);
                Book b=new Book();b.title=txt(d,"title",200);b.isbn=txt(d,"isbn",40);b.author=txt(d,"author",150);b.category=txt(d,"category",80);b.copies=integer(d,"copies",1,10000);b.resourceUrl=https(d,"resourceUrl",false);
                check(db.list(Book.class,inst).stream().noneMatch(x->x.isbn.equalsIgnoreCase(b.isbn)),"ISBN already catalogued");yield db.add(inst,b).id;
            }
            case "library/reserve","library/issue" -> {
                boolean reserve=command.equals("reserve");auth.actor(username,reserve?ROLE_STUDENT:ROLE_LIBRARIAN);
                String sid=reserve?auth.own(a).getId():auth.student(a,txt(d,"studentId",80)).getId();
                Book b=db.byId(Book.class,inst,txt(d,"bookId",80),true);var list=db.list(Loan.class,inst);
                var existing=list.stream().filter(l->l.bookId.equals(b.id)&&l.studentId.equals(sid)&&Set.of("ISSUED","RESERVED").contains(l.status)).findFirst();
                check(!reserve||existing.isEmpty(),"You already have an active loan or reservation");
                if(reserve){Loan l=new Loan();l.bookId=b.id;l.studentId=sid;yield db.add(inst,l).id;}
                check(list.stream().filter(l->l.bookId.equals(b.id)&&l.status.equals("ISSUED")).count()<b.copies,"No copy available");
                check(existing.isEmpty()||existing.get().status.equals("RESERVED"),"Student already has this book");
                Loan l=existing.orElseGet(()->{Loan x=new Loan();x.bookId=b.id;x.studentId=sid;return db.add(inst,x);});l.status="ISSUED";l.issueDate=LocalDate.now();l.dueDate=l.issueDate.plusDays(loanDays);
                auth.notify(a,sid,"Library loan issued",b.title+" · due "+l.dueDate,"/campus/library");yield l.id;
            }
            case "library/return","library/renew" -> {
                auth.actor(username,ROLE_LIBRARIAN);
                Loan l=db.byId(Loan.class,inst,txt(d,"id",80),true);check(l.status.equals("ISSUED"),"Loan is not active");
                if(command.equals("renew")){check(l.renewals<2&&!l.dueDate.isBefore(LocalDate.now()),"Renewal limit or overdue loan");check(db.list(Loan.class,inst).stream().noneMatch(x->x.bookId.equals(l.bookId)&&x.status.equals("RESERVED")),"Another student has reserved this book");l.dueDate=l.dueDate.plusDays(loanDays);l.renewals++;}
                else{l.status="RETURNED";l.returnDate=LocalDate.now();long late=Math.max(0,java.time.temporal.ChronoUnit.DAYS.between(l.dueDate,l.returnDate));l.feeId=auth.charge(a,l.studentId,"Library fine",dailyFine.multiply(BigDecimal.valueOf(late)),LocalDate.now().plusDays(14));}
                yield l.id;
            }
            case "hostel/add-room" -> {
                auth.actor(username,ROLE_WARDEN);Room r=new Room();r.hostel=txt(d,"hostel",100);r.room=txt(d,"room",40);r.capacity=integer(d,"capacity",1,20);r.fee=decimal(d,"fee","0","1000000");check(db.list(Room.class,inst).stream().noneMatch(x->x.hostel.equalsIgnoreCase(r.hostel)&&x.room.equalsIgnoreCase(r.room)),"Room already exists");yield db.add(inst,r).id;
            }
            case "hostel/allocate" -> {
                auth.actor(username,ROLE_WARDEN);String sid=auth.student(a,txt(d,"studentId",80)).getId();Room r=db.byId(Room.class,inst,txt(d,"roomId",80),true);
                var list=db.list(HostelAllocation.class,inst);check(list.stream().noneMatch(x->x.active&&x.studentId.equals(sid)),"Student already allocated");check(list.stream().filter(x->x.active&&x.roomId.equals(r.id)).count()<r.capacity,"Room at capacity");
                HostelAllocation x=new HostelAllocation();x.studentId=sid;x.roomId=r.id;x.startDate=LocalDate.now();x.feeId=auth.charge(a,sid,"Hostel fee",r.fee,LocalDate.now().plusDays(30));auth.notify(a,sid,"Hostel allocated",r.hostel+" · "+r.room,"/campus/hostel");yield db.add(inst,x).id;
            }
            case "hostel/release" -> {auth.actor(username,ROLE_WARDEN);HostelAllocation x=db.byId(HostelAllocation.class,inst,txt(d,"id",80),true);check(x.active,"Already released");x.active=false;x.endDate=LocalDate.now();yield x.id;}
            case "hostel/request" -> {
                auth.actor(username,ROLE_STUDENT);String sid=auth.own(a).getId();check(db.list(HostelAllocation.class,inst).stream().anyMatch(x->x.active&&x.studentId.equals(sid)),"No active hostel allocation");HostelRequest r=new HostelRequest();r.studentId=sid;r.category=txt(d,"category",50);check(Set.of("OUT_PASS","ROOM_CHANGE","MAINTENANCE").contains(r.category),"Invalid request type");r.reason=txt(d,"reason",2000);
                if(r.category.equals("OUT_PASS")){r.fromDate=date(d,"fromDate");r.toDate=date(d,"toDate");check(!r.fromDate.isBefore(LocalDate.now())&&!r.toDate.isBefore(r.fromDate),"Invalid dates");}yield db.add(inst,r).id;
            }
            case "hostel/resolve" -> {
                auth.actor(username,ROLE_WARDEN);HostelRequest r=db.byId(HostelRequest.class,inst,txt(d,"id",80),true);check(r.status.equals("PENDING"),"Already reviewed");String s=txt(d,"status",20);check(Set.of("APPROVED","REJECTED").contains(s),"Invalid decision");r.status=s;r.remarks=txt(d,"remarks",2000);auth.notify(a,r.studentId,"Hostel request "+s,r.remarks,"/campus/hostel");yield r.id;
            }
            case "transport/add-route" -> {
                auth.actor(username,ROLE_TRANSPORT);Route r=new Route();r.name=txt(d,"name",100);r.vehicle=txt(d,"vehicle",40);r.driver=txt(d,"driver",100);r.stops=txt(d,"stops",2000);r.fee=decimal(d,"fee","0","1000000");yield db.add(inst,r).id;
            }
            case "transport/allocate" -> {
                auth.actor(username,ROLE_TRANSPORT);String sid=auth.student(a,txt(d,"studentId",80)).getId();Route r=db.byId(Route.class,inst,txt(d,"routeId",80),true);String stop=txt(d,"stop",100);check(Arrays.stream(r.stops.split(",")).map(String::trim).anyMatch(x->x.equalsIgnoreCase(stop)),"Stop is not on route");check(db.list(TransportAllocation.class,inst).stream().noneMatch(x->x.active&&x.studentId.equals(sid)),"Student already allocated");
                TransportAllocation x=new TransportAllocation();x.studentId=sid;x.routeId=r.id;x.stop=stop;x.feeId=auth.charge(a,sid,"Transport fee",r.fee,LocalDate.now().plusDays(30));auth.notify(a,sid,"Transport allocated",r.name+" · "+stop,"/campus/transport");yield db.add(inst,x).id;
            }
            case "transport/release" -> {auth.actor(username,ROLE_TRANSPORT);TransportAllocation x=db.byId(TransportAllocation.class,inst,txt(d,"id",80),true);check(x.active,"Already released");x.active=false;yield x.id;}
            case "transport/location" -> {
                auth.actor(username,ROLE_TRANSPORT);Route r=db.byId(Route.class,inst,txt(d,"id",80),true);try{double lat=Double.parseDouble(String.valueOf(d.get("latitude"))),lon=Double.parseDouble(String.valueOf(d.get("longitude")));check(Double.isFinite(lat)&&Double.isFinite(lon)&&lat>=-90&&lat<=90&&lon>=-180&&lon<=180,"Invalid coordinates");r.latitude=lat;r.longitude=lon;r.locationAt=Instant.now();}catch(NumberFormatException e){throw new BadRequestException("Invalid coordinates");}yield r.id;
            }
            case "transport/alert" -> {auth.actor(username,ROLE_TRANSPORT);Route r=db.byId(Route.class,inst,txt(d,"id",80),true);r.alert=txt(d,"alert",400);db.list(TransportAllocation.class,inst).stream().filter(x->x.active&&x.routeId.equals(r.id)).forEach(x->auth.notify(a,x.studentId,"Transport update",r.alert,"/campus/transport"));yield r.id;}
            case "events/create" -> {
                auth.actor(username,ROLE_ADMIN,ROLE_PRINCIPAL,ROLE_HOD);Event e=new Event();e.title=txt(d,"title",150);e.category=txt(d,"category",80);e.venue=txt(d,"venue",150);e.description=txt(d,"description",4000);e.startsAt=dateTime(d,"startsAt");e.endsAt=dateTime(d,"endsAt");e.capacity=integer(d,"capacity",1,100000);e.department=auth.is(a,ROLE_HOD)?a.getDepartment():opt(d,"department",120);check(e.startsAt.isAfter(LocalDateTime.now())&&e.endsAt.isAfter(e.startsAt),"Invalid event dates");yield db.add(inst,e).id;
            }
            case "events/register","events/cancel" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_FACULTY,ROLE_ALUMNI,ROLE_INSTRUCTOR);Event e=db.byId(Event.class,inst,txt(d,"id",80),true);String dept=auth.is(a,ROLE_STUDENT)?auth.own(a).getDepartment():a.getDepartment();check(e.published&&(e.department==null||Objects.equals(e.department,dept))&&e.startsAt.isAfter(LocalDateTime.now()),"Event not available");
                var regs=db.list(Registration.class,inst);var current=regs.stream().filter(r->r.eventId.equals(e.id)&&r.userId.equals(a.getId())).findFirst();
                if(command.equals("cancel")){check(current.isPresent()&&current.get().active,"No registration");current.get().active=false;yield current.get().id;}
                check(current.isEmpty()||!current.get().active,"Already registered");check(regs.stream().filter(r->r.eventId.equals(e.id)&&r.active).count()<e.capacity,"Event is full");
                if(current.isPresent()){current.get().active=true;yield current.get().id;}Registration r=new Registration();r.eventId=e.id;r.userId=a.getId();yield db.add(inst,r).id;
            }
            case "grievances/submit" -> {
                auth.actor(username,ROLE_STUDENT,ROLE_PARENT);Grievance g=new Grievance();g.userId=a.getId();g.category=txt(d,"category",80);g.description=txt(d,"description",4000);g.confidential=flag(d,"confidential")||g.category.equals("ANTI_RAGGING");g.assignedRole=g.confidential?"ROLE_PRINCIPAL":g.category.equals("ACADEMIC")&&auth.is(a,ROLE_STUDENT)?"ROLE_HOD":"ROLE_ADMIN";g.dueAt=Instant.now().plus(Duration.ofDays(7));yield db.add(inst,g).id;
            }
            case "grievances/resolve" -> {
                auth.actor(username,ROLE_ADMIN,ROLE_HOD,ROLE_PRINCIPAL);Grievance g=db.byId(Grievance.class,inst,txt(d,"id",80),true);if(!canRead(a,g)||g.userId.equals(a.getId()))throw new org.springframework.security.access.AccessDeniedException("Not assigned");check(!g.status.equals("CLOSED"),"Case closed");String status=txt(d,"status",20);check(Set.of("IN_REVIEW","CLOSED").contains(status),"Invalid status");g.status=status;g.response=txt(d,"response",2000);auth.users.findById(g.userId).ifPresent(u->auth.notifyUser(u,"Grievance updated","Your case status is "+status,"/campus/grievances"));yield g.id;
            }
            case "leave/apply" -> {
                auth.actor(username,ROLE_FACULTY,ROLE_INSTRUCTOR,ROLE_COORDINATOR,ROLE_HOD);Leave l=new Leave();l.userId=a.getId();l.department=a.getDepartment();l.category=txt(d,"category",60);l.reason=txt(d,"reason",2000);l.fromDate=date(d,"fromDate");l.toDate=date(d,"toDate");check(!l.fromDate.isBefore(LocalDate.now())&&!l.toDate.isBefore(l.fromDate),"Invalid dates");if(auth.is(a,ROLE_HOD)||l.department==null)l.status="PENDING_PRINCIPAL";yield db.add(inst,l).id;
            }
            case "leave/review" -> {
                auth.actor(username,ROLE_HOD,ROLE_PRINCIPAL);Leave l=db.byId(Leave.class,inst,txt(d,"id",80),true);check(!l.userId.equals(a.getId()),"Cannot review own request");boolean hod=auth.is(a,ROLE_HOD);check(hod?l.status.equals("PENDING_HOD")&&Objects.equals(a.getDepartment(),l.department):l.status.equals("PENDING_PRINCIPAL"),"Not awaiting your approval");String decision=txt(d,"status",20);check(Set.of("APPROVED","REJECTED").contains(decision),"Invalid decision");l.status=decision.equals("APPROVED")&&hod?"PENDING_PRINCIPAL":decision;l.remarks=txt(d,"remarks",2000);auth.users.findById(l.userId).ifPresent(u->auth.notifyUser(u,"Leave updated",l.status,"/campus/leave"));yield l.id;
            }
            default -> throw new ResourceNotFoundException("Unknown campus action");
        };
        db.flush();auth.audit(a,module.toUpperCase(Locale.ROOT)+"_"+command.toUpperCase(Locale.ROOT),id,"Campus workflow");return row("id",id);
    }
}
